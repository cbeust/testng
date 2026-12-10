package org.testng.internal;

import static org.testng.internal.ClassHelper.getAvailableMethods;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.testng.DataProviderHolder;
import org.testng.IClass;
import org.testng.IInstanceInfo;
import org.testng.ITestContext;
import org.testng.ITestObjectFactory;
import org.testng.TestNGException;
import org.testng.annotations.IAnnotation;
import org.testng.annotations.IObjectFactoryAnnotation;
import org.testng.internal.annotations.AnnotationHelper;
import org.testng.internal.annotations.IAnnotationFinder;
import org.testng.xml.XmlClass;

/**
 * Finds the test classes of a {@code <test>} and creates an {@link IClass} for each one.
 *
 * <p>The constructor does all the work. It skips each class that has no TestNG annotation. It runs
 * each enabled {@code @Factory} method or constructor of the other classes, and adds the classes of
 * the instances that the factory returns. It also runs a method with {@code @ObjectFactory} to get
 * the object factory, when one of the classes has such a method.
 *
 * @author <a href="mailto:cedric@beust.com">Cedric Beust</a>
 */
public class TestNGClassFinder extends BaseClassFinder {

  private static final String PREFIX = "[TestNGClassFinder]";
  private final ITestContext m_testContext;
  private final Map<Class<?>, List<IObject.IdentifiableObject>> m_instanceMap = new HashMap<>();
  private final DataProviderHolder holder;
  private final ITestObjectFactory objectFactory;
  private final IAnnotationFinder annotationFinder;

  private @Nullable String m_factoryCreationFailedMessage = null;

  /**
   * Returns the message of the last factory that this finder called, about a call that created no
   * instance. Each factory call replaces the message. A factory in a class that another factory
   * created runs in a nested finder, and its message is not kept here.
   *
   * @return the message, or {@code null} when that factory created an instance in each call.
   */
  public @Nullable String getFactoryCreationFailedMessage() {
    return m_factoryCreationFailedMessage;
  }

  /**
   * Finds the test classes and runs their factories. Call {@link #findTestClasses()} to get the
   * result.
   *
   * @param cim the classes of the {@code <test>}, with the {@code <class>} tags that name them.
   * @param instanceMap the instances that already exist for each class. The first instance of a
   *     class becomes the instance of its {@link IClass}.
   * @param configuration gives the annotation finder and the object factory.
   * @param testContext the context of the {@code <test>}.
   * @param holder the data provider listeners and interceptors for the factories.
   * @throws IllegalArgumentException when {@code instanceMap} is {@code null}.
   */
  public TestNGClassFinder(
      ClassInfoMap cim,
      Map<Class<?>, List<IObject.IdentifiableObject>> instanceMap,
      IConfiguration configuration,
      ITestContext testContext,
      DataProviderHolder holder) {
    if (instanceMap == null) {
      throw new IllegalArgumentException("instanceMap must not be null");
    }

    m_testContext = testContext;
    this.holder = holder;
    annotationFinder = configuration.getAnnotationFinder();

    // The classes to examine. A factory can add more classes later.
    Set<Class<?>> allClasses = cim.getClasses();

    objectFactory =
        createObjectFactory(
            allClasses,
            Objects.requireNonNull(
                configuration.getObjectFactory(), "no object factory is configured"));

    for (Class<?> cls : allClasses) {
      processClass(cim, instanceMap, configuration, cls);
    }

    // Give each IClass the instances that the factories created for its class.
    for (Map.Entry<Class<?>, List<IObject.IdentifiableObject>> entry : m_instanceMap.entrySet()) {
      Class<?> clazz = entry.getKey();
      for (IObject.IdentifiableObject instance : entry.getValue()) {
        IClass ic = getIClass(clazz);
        IObject.cast(ic).ifPresent(it -> it.addObject(instance));
      }
    }
  }

  private void processClass(
      ClassInfoMap cim,
      Map<Class<?>, List<IObject.IdentifiableObject>> instanceMap,
      IConfiguration configuration,
      Class<?> cls) {
    if (null == cls) {
      Utils.log(PREFIX, 5, "[WARN] FOUND NULL CLASS");
      return;
    }

    if (isNotTestNGClass(cls, annotationFinder, cim.getXmlClass(cls))) {
      Utils.log(PREFIX, 3, "SKIPPING CLASS " + cls + " no TestNG annotations found");
      return;
    }
    List<IObject.IdentifiableObject> allInstances = instanceMap.get(cls);
    IObject.IdentifiableObject thisInstance =
        allInstances != null && !allInstances.isEmpty() ? allInstances.get(0) : null;

    // Skip an abstract class that has no instance, because TestNG cannot create one.
    if ((null == thisInstance) && Modifier.isAbstract(cls.getModifiers())) {
      Utils.log("", 5, "[WARN] Found an abstract class with no valid instance attached: " + cls);
      return;
    }

    if ((null == thisInstance) && cls.isAnonymousClass()) {
      Utils.log("", 5, "[WARN] Found an anonymous class with no valid instance attached" + cls);
      return;
    }

    IClass ic =
        findOrCreateIClass(
            m_testContext,
            cls,
            cim.getXmlClass(cls),
            thisInstance,
            annotationFinder,
            objectFactory);
    if (ic == null) {
      return;
    }
    putIClass(cls, ic);

    List<ConstructorOrMethod> factoryMethods =
        ClassHelper.findDeclaredFactoryMethods(cls, annotationFinder);
    for (ConstructorOrMethod factoryMethod : factoryMethods) {
      processMethod(configuration, ic, factoryMethod);
    }
  }

  private void processMethod(
      IConfiguration configuration, IClass ic, ConstructorOrMethod factoryMethod) {
    if (!factoryMethod.getEnabled()) {
      return;
    }
    ClassInfoMap moreClasses = processFactory(configuration, ic, factoryMethod);

    if (moreClasses.isEmpty()) {
      return;
    }

    TestNGClassFinder finder =
        new TestNGClassFinder(
            moreClasses,
            m_instanceMap,
            configuration,
            m_testContext,
            new DataProviderHolder(configuration));

    for (IClass ic2 : finder.findTestClasses()) {
      putIClass(ic2.getRealClass(), ic2);
    }
  }

  private static boolean excludeFactory(FactoryMethod fm, ITestContext ctx) {
    // Use the containsAll() implementation of a HashSet so that it delegates the call to
    // underlying HashMap which is more efficient than the one defined in Collection.
    // Please refer to https://stackoverflow.com/a/39575190 for more information.
    return fm.getGroups().length != 0
        && new HashSet<>(ctx.getCurrentXmlTest().getExcludedGroups())
            .containsAll(Arrays.asList(fm.getGroups()));
  }

  private ClassInfoMap processFactory(
      IConfiguration configuration, IClass ic, ConstructorOrMethod factoryMethod) {
    IObject.IdentifiableObject[] theseInstances = IObject.objects(ic, false);

    IObject.IdentifiableObject instance = theseInstances.length != 0 ? theseInstances[0] : null;
    FactoryMethod fm =
        new FactoryMethod(
            factoryMethod,
            instance,
            annotationFinder,
            m_testContext,
            objectFactory,
            holder,
            configuration);
    ClassInfoMap moreClasses = new ClassInfoMap();

    if (excludeFactory(fm, m_testContext)) {
      return moreClasses;
    }

    // Find the class of each instance that the factory returned. Read it from an IInstanceInfo, or
    // else from the instance itself.
    int i = 0;
    for (IParameterInfo o : fm.invoke()) {
      if (o == null) {
        throw new TestNGException(
            "The factory " + fm + " returned a null instance" + "at index " + i);
      }
      Class<?> oneMoreClass;
      if (o.isLazilyInitialized()) {
        // A lazy factory is a constructor, so its class is the declaring class. TestNG does not
        // create the instance to read it. A lazy instance is never an IInstanceInfo.
        addInstance(new IObject.IdentifiableObject(o));
        oneMoreClass = o.getTargetClass();
      } else {
        Object objToInspect = o.getInstance();
        if (objToInspect instanceof IInstanceInfo) {
          IInstanceInfo<?> ii = (IInstanceInfo<?>) objToInspect;
          addInstance(ii);
          oneMoreClass = ii.getInstanceClass();
        } else {
          addInstance(new IObject.IdentifiableObject(o));
          oneMoreClass = objToInspect == null ? null : objToInspect.getClass();
        }
      }
      if (oneMoreClass != null && !classExists(oneMoreClass)) {
        moreClasses.addClass(oneMoreClass);
      }
      i++;
    }
    this.m_factoryCreationFailedMessage = fm.getFactoryCreationFailedMessage();
    return moreClasses;
  }

  // TODO use the logic somewhere
  private ITestObjectFactory createObjectFactory(
      Set<Class<?>> allClasses, ITestObjectFactory fallback) {
    for (Class<?> cls : allClasses) {

      try {
        if (cls == null) {
          continue;
        }
        Method[] ms;
        try {
          ms = cls.getMethods();
        } catch (NoClassDefFoundError e) {
          // https://github.com/cbeust/testng/issues/602
          Utils.log(
              PREFIX,
              5,
              "[WARN] Can't link and determine methods of " + cls + "(" + e.getMessage() + ")");
          ms = new Method[0];
        }
        Set<Method> objectMethods =
            Arrays.stream(Object.class.getMethods()).collect(Collectors.toSet());
        ms = Arrays.stream(ms).filter(m -> !objectMethods.contains(m)).toArray(Method[]::new);
        for (Method m : ms) {

          IAnnotation a = annotationFinder.findAnnotation(m, IObjectFactoryAnnotation.class);
          if (a == null) {
            continue;
          }
          if (!ITestObjectFactory.class.isAssignableFrom(m.getReturnType())) {
            throw new TestNGException("Return type of " + m + " is not IObjectFactory");
          }
          try {

            if (m.getParameterTypes().length > 0
                && m.getParameterTypes()[0].equals(ITestContext.class)) {
              return (ITestObjectFactory) m.invoke(fallback.newInstance(cls), m_testContext);
            }
            return (ITestObjectFactory) m.invoke(fallback.newInstance(cls));
          } catch (Exception ex) {
            throw new TestNGException("Error creating object factory: " + cls, ex);
          }
        }
      } catch (NoClassDefFoundError e) {
        Utils.log(
            PREFIX,
            1,
            "Unable to read methods on class "
                + cls.getName()
                + " - unable to resolve class reference "
                + e.getMessage());
        for (XmlClass xmlClass : m_testContext.getCurrentXmlTest().getXmlClasses()) {
          if (xmlClass.loadClasses() && xmlClass.getName().equals(cls.getName())) {
            throw e;
          }
        }
      }
    }
    return fallback;
  }

  private static boolean isNotTestNGClass(
      Class<?> c, IAnnotationFinder annotationFinder, @Nullable XmlClass xmlClass) {
    return !isTestNGClass(c, annotationFinder, xmlClass);
  }

  /**
   * Tells whether the class, or one of its superclasses, has a TestNG annotation. The search looks
   * at the class, its methods and its public constructors.
   *
   * @return {@code true} when it finds a TestNG annotation.
   * @throws TestNGException when a class reference cannot be resolved and a {@code <class>} tag
   *     names the class.
   */
  private static boolean isTestNGClass(
      Class<?> c, IAnnotationFinder annotationFinder, @Nullable XmlClass xmlClass) {
    Class<?> cls = c;
    boolean result = false;

    try {
      for (Class<? extends IAnnotation> annotation : AnnotationHelper.getAllAnnotations()) {
        for (cls = c; cls != null; cls = cls.getSuperclass()) {
          // Try on the methods
          for (Method m : getAvailableMethods(cls)) {
            IAnnotation ma = annotationFinder.findAnnotation(cls, m, annotation);
            if (null != ma) {
              // Do not stop at the first match. A lookup can run the annotation transformers, such
              // as IgnoreListener. So look at each method, class and constructor.
              result = true;
            }
          }

          // Try on the class
          IAnnotation a = annotationFinder.findAnnotation(cls, annotation);
          if (null != a) {
            // Do not stop at the first match. See the comment on the methods above.
            result = true;
          }

          // Try on the constructors
          for (Constructor<?> ctor : cls.getConstructors()) {
            IAnnotation ca = annotationFinder.findAnnotation(ctor, annotation);
            if (null != ca) {
              // Do not stop at the first match. See the comment on the methods above.
              result = true;
            }
          }
        }
      }

      return result;

    } catch (NoClassDefFoundError e) {
      String message =
          "Unable to read methods on class "
              + cls.getName()
              + " - unable to resolve class reference "
              + e.getMessage();
      Utils.log(PREFIX, 1, message);
      // Named <class> tags load classes. Package scanning does not (GITHUB-602).
      // ClassInfoMap already ties a nested class to that enclosing tag.
      if (xmlClass != null && xmlClass.loadClasses()) {
        throw new TestNGException(message, e);
      }
      return false;
    }
  }

  // IInstanceInfo<T> should be replaced by IInstanceInfo<?> but eclipse complains against it.
  // See: https://github.com/cbeust/testng/issues/1070
  private <T> void addInstance(IInstanceInfo<T> ii) {
    addInstance(ii.getInstanceClass(), new IObject.IdentifiableObject(ii.getInstance()));
  }

  private void addInstance(IObject.IdentifiableObject o) {
    Object wrapped = o.getInstance();
    Class<?> key = wrapped.getClass();
    if (wrapped instanceof IParameterInfo) {
      // Use the target class. A lazy IParameterInfo knows it without creating the instance.
      // A lazy IParameterInfo that failed to build has no target class. Then use the class of the
      // wrapper, so the instance is not lost.
      Class<?> targetClass = ((IParameterInfo) wrapped).getTargetClass();
      if (targetClass != null) {
        key = targetClass;
      }
    }
    addInstance(key, o);
  }

  // Class<S> should be replaced by Class<? extends T> but java doesn't fail as expected
  // See: https://github.com/cbeust/testng/issues/1070
  private <T, S extends T> void addInstance(Class<S> clazz, IObject.IdentifiableObject instance) {
    List<IObject.IdentifiableObject> instances =
        m_instanceMap.computeIfAbsent(clazz, key -> new ArrayList<>());
    instances.add(instance);
  }
}
