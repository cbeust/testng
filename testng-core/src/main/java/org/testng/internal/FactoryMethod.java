package org.testng.internal;

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.testng.DataProviderHolder;
import org.testng.IDataProviderInterceptor;
import org.testng.IDataProviderListener;
import org.testng.IFactory;
import org.testng.IInstanceInfo;
import org.testng.ITestContext;
import org.testng.ITestMethodFinder;
import org.testng.ITestNGListener;
import org.testng.ITestNGMethod;
import org.testng.ITestObjectFactory;
import org.testng.TestNGException;
import org.testng.annotations.IFactoryAnnotation;
import org.testng.annotations.IListenersAnnotation;
import org.testng.annotations.Lazy;
import org.testng.collections.CollectionUtils;
import org.testng.internal.annotations.IAnnotationFinder;
import org.testng.internal.invokers.ParameterHolder;
import org.testng.xml.XmlTest;

/**
 * A method or a constructor with {@code @Factory}. {@link #invoke()} calls it, and returns the test
 * instances that it creates.
 */
public class FactoryMethod extends BaseTestMethod {

  private final @Nullable IFactoryAnnotation factoryAnnotation;
  private final @Nullable Object m_instance;
  private final ITestContext m_testContext;
  private @Nullable String m_factoryCreationFailedMessage = null;
  private final DataProviderHolder holder;
  private final boolean m_lazy;

  /**
   * Returns the message about a factory method that created no instance in a call.
   *
   * @return the message, or {@code null} when each call created at least one instance.
   */
  public @Nullable String getFactoryCreationFailedMessage() {
    return m_factoryCreationFailedMessage;
  }

  private void init(
      @Nullable Object instance, IAnnotationFinder annotationFinder, ConstructorOrMethod com) {
    IListenersAnnotation annotation =
        annotationFinder.findAnnotation(com.getDeclaringClass(), IListenersAnnotation.class);
    if (annotation == null) {
      return;
    }
    Class<? extends ITestNGListener>[] listeners = annotation.getValue();
    for (Class<? extends ITestNGListener> listener : listeners) {
      Object obj = instance;
      if (obj == null) {
        try {
          obj = m_objectFactory.newInstance(listener);
        } catch (TestNGException e) {
          // TODO: log this failure.
        }
      }

      if (obj != null) {
        if (IDataProviderListener.class.isAssignableFrom(obj.getClass())) {
          holder.addListener((IDataProviderListener) obj);
        }
        if (IDataProviderInterceptor.class.isAssignableFrom(obj.getClass())) {
          holder.addInterceptor((IDataProviderInterceptor) obj);
        }
      }
    }
  }

  // The constructor is package-private on purpose, because nothing outside this package calls
  // it.
  FactoryMethod(
      ConstructorOrMethod com,
      IObject.@Nullable IdentifiableObject identifiable,
      IAnnotationFinder annotationFinder,
      ITestContext testContext,
      ITestObjectFactory objectFactory,
      DataProviderHolder holder,
      IConfiguration configuration) {
    super(objectFactory, com.getName(), com, annotationFinder, identifiable);
    this.holder = holder;
    Object instance = IObject.IdentifiableObject.unwrap(identifiable);
    init(instance, annotationFinder, com);
    Utils.checkInstanceOrStatic(instance, com.getMethod());
    Utils.checkReturnType(com.getMethod(), Object[].class, IInstanceInfo[].class);
    Class<?> declaringClass = com.getDeclaringClass();
    if (instance != null && !declaringClass.isAssignableFrom(instance.getClass())) {
      Object embedded = IParameterInfo.embeddedInstance(instance);
      Class<?> cls = (embedded != null ? embedded : instance).getClass();
      String msg =
          "Found a default constructor and also a Factory method when working with "
              + declaringClass.getName()
              + ". Root cause: Mismatch between instance/method classes:["
              + cls.getName()
              + "] ["
              + declaringClass.getName()
              + "]";
      throw new TestNGException(msg);
    }
    if (instance == null
        && com.getMethod() != null
        && !Modifier.isStatic(com.getMethod().getModifiers())) {
      throw new TestNGException(
          "An inner factory method MUST be static. But '"
              + com.getMethod().getName()
              + "' from '"
              + declaringClass.getName()
              + "' is not.");
    }
    if (com.getMethod() != null && !Modifier.isPublic(com.getMethod().getModifiers())) {
      try {
        com.makeAccessible();
      } catch (SecurityException e) {
        throw new TestNGException(com.getMethod().getName() + " must be public", e);
      }
    }

    factoryAnnotation = annotationFinder.findAnnotation(com, IFactoryAnnotation.class);

    m_instance = getInstance();
    m_testContext = testContext;
    m_lazy = resolveLazy(com, configuration);
    NoOpTestClass tc = new NoOpTestClass();
    tc.setTestClass(declaringClass);
    m_testClass = tc;
    m_groups =
        getAllGroups(
            objectFactory, declaringClass, testContext.getCurrentXmlTest(), annotationFinder);
  }

  /**
   * Tells if this factory creates its instances only when TestNG needs them.
   *
   * <p>A value of {@code @Factory(lazy = ...)} decides first. Without it, the {@code lazy-factory}
   * attribute of the suite decides. Without that, the {@link IConfiguration} decides, and the
   * default is to create the instances at once. Only a factory on a constructor can be lazy.
   */
  private boolean resolveLazy(ConstructorOrMethod com, IConfiguration configuration) {
    // A factory method always creates its instances at once.
    if (com.getConstructor() == null) {
      return false;
    }
    Lazy annotationLazy = factoryAnnotation == null ? Lazy.UNSET : factoryAnnotation.getLazy();
    if (annotationLazy == null) {
      annotationLazy = Lazy.UNSET;
    }
    switch (annotationLazy) {
      case TRUE:
        return true;
      case FALSE:
        return false;
      case UNSET:
      default:
        Boolean suiteLazy = m_testContext.getCurrentXmlTest().getSuite().getLazyFactory();
        if (suiteLazy != null) {
          return suiteLazy;
        }
        return configuration != null && configuration.isLazyFactoryInstantiation();
    }
  }

  private static String[] getAllGroups(
      ITestObjectFactory objectFactory,
      Class<?> declaringClass,
      XmlTest xmlTest,
      IAnnotationFinder annotationFinder) {
    // The groups of the factory are the groups of all its test methods.
    ITestMethodFinder testMethodFinder =
        new TestNGMethodFinder(objectFactory, new RunInfo(() -> xmlTest), annotationFinder);
    ITestNGMethod[] testMethods = testMethodFinder.getTestMethods(declaringClass, xmlTest);
    Set<String> groups = new HashSet<>();
    for (ITestNGMethod method : testMethods) {
      groups.addAll(Arrays.asList(method.getGroups()));
    }
    return groups.toArray(new String[0]);
  }

  /**
   * Creates the test instances of the factory, from each row of its data provider. Without a data
   * provider, there is one row.
   *
   * <p>{@code @Factory(indices = ...)} keeps only the instances at those places in the whole
   * output. A factory method runs for each row. A constructor runs only for the rows at those
   * places. A lazy factory does not run the constructor here. It returns placeholders that create
   * their instance later.
   *
   * @return the instances, each with its factory data.
   * @throws TestNGException when the factory or the object factory throws, or when reading a row of
   *     the data provider throws.
   */
  public IParameterInfo[] invoke() {
    List<IParameterInfo> result = new ArrayList<>();

    Map<String, String> allParameterNames = new HashMap<>();
    Parameters.MethodParameters methodParameters =
        new Parameters.MethodParameters(
            m_testContext.getCurrentXmlTest().getAllParameters(),
            findMethodParameters(m_testContext.getCurrentXmlTest()),
            null,
            null,
            m_testContext,
            null /* testResult */);

    ParameterHolder parameterHolder =
        Parameters.handleParameters(
            m_objectFactory,
            this,
            allParameterNames,
            m_instance,
            methodParameters,
            m_testContext.getCurrentXmlTest().getSuite(),
            m_annotationFinder,
            null /* fedInstance */,
            this.holder,
            "@Factory");

    try {
      List<Integer> indices =
          Objects.requireNonNull(factoryAnnotation, "no @Factory annotation on a factory method")
              .getIndices();
      int position = 0;
      IFactory factory = new FactoryDescriptor(getConstructorOrMethod(), m_lazy);
      for (Object @Nullable [] parameters :
          CollectionUtils.asIterable(parameterHolder.parameters)) {
        if (parameters == null) {
          // skipped value
          continue;
        }
        ConstructorOrMethod com = getConstructorOrMethod();
        if (com.getMethod() != null) {
          Object[] testInstances = (Object[]) com.getMethod().invoke(m_instance, parameters);
          if (testInstances == null) {
            testInstances = new Object[] {};
          }
          if (testInstances.length == 0) {
            this.m_factoryCreationFailedMessage =
                String.format(
                    "The Factory method %s.%s() should have produced at-least one instance.",
                    com.getDeclaringClass().getName(), com.getName());
          }
          // One call can return several instances. The slot in testInstances tells them apart. The
          // call gives only the place where they start.
          if (indices == null || indices.isEmpty()) {
            for (int slot = 0; slot < testInstances.length; slot++) {
              result.add(
                  new ParameterInfo(
                      testInstances[slot],
                      new FactoryInstance(position, slot, parameters, factory)));
            }
          } else {
            for (Integer index : indices) {
              int slot = index - position;
              if (slot >= 0 && slot < testInstances.length) {
                result.add(
                    new ParameterInfo(
                        testInstances[slot],
                        new FactoryInstance(position, slot, parameters, factory)));
              }
            }
          }
          position += testInstances.length;
        } else {
          if (indices == null || indices.isEmpty() || indices.contains(position)) {
            // A constructor factory creates one instance in each call. So the slot is always 0,
            // and the place of the call is also the place of the instance.
            if (m_lazy) {
              // An Iterator<Object[]> can return the same array for every row. A constructor that
              // runs at once reads the values at once, so it is not affected. A lazy instance keeps
              // the array until it is created later. So copy the row, to keep each instance with
              // its own parameters.
              Object[] rowParameters = parameters.clone();
              Constructor<?> constructor = com.requireConstructor();
              result.add(
                  new LazyParameterInfo(
                      new FactoryInstance(position, 0, rowParameters, factory),
                      com.getDeclaringClass(),
                      () -> m_objectFactory.newInstance(constructor, rowParameters)));
            } else {
              Object instance =
                  Objects.requireNonNull(
                      m_objectFactory.newInstance(com.requireConstructor(), parameters),
                      "the object factory produced a @Factory instance");
              result.add(
                  new ParameterInfo(
                      instance, new FactoryInstance(position, 0, parameters, factory)));
            }
          }
          position++;
        }
      }
    } catch (Throwable t) {
      ConstructorOrMethod com = getConstructorOrMethod();
      throw new TestNGException(
          "The factory method "
              + com.getDeclaringClass()
              + "."
              + com.getName()
              + "() threw an exception",
          t);
    } finally {
      // Release the resource behind a data provider that loads its rows late, for example a
      // Stream. The factory has read the rows that it needs.
      parameterHolder.close();
    }

    return result.toArray(new IParameterInfo[0]);
  }

  @Override
  public ITestNGMethod clone() {
    throw new IllegalStateException("clone is not supported for FactoryMethod");
  }
}
