package org.testng.internal;

import java.lang.annotation.Annotation;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.IntPredicate;
import org.jspecify.annotations.Nullable;
import org.testng.DataProviderHolder;
import org.testng.IDataProviderInterceptor;
import org.testng.IDataProviderListener;
import org.testng.IDataProviderMethod;
import org.testng.IParameterResolver;
import org.testng.IRetryDataProvider;
import org.testng.ITestClass;
import org.testng.ITestContext;
import org.testng.ITestNGMethod;
import org.testng.ITestObjectFactory;
import org.testng.ITestResult;
import org.testng.TestNGException;
import org.testng.annotations.AfterClass;
import org.testng.annotations.AfterGroups;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.AfterSuite;
import org.testng.annotations.AfterTest;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.BeforeGroups;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.BeforeSuite;
import org.testng.annotations.BeforeTest;
import org.testng.annotations.Factory;
import org.testng.annotations.IDataProviderAnnotation;
import org.testng.annotations.IFactoryAnnotation;
import org.testng.annotations.IParametersAnnotation;
import org.testng.annotations.ITestAnnotation;
import org.testng.annotations.Test;
import org.testng.internal.annotations.AnnotationHelper;
import org.testng.internal.annotations.IAnnotationFinder;
import org.testng.internal.annotations.IDataProvidable;
import org.testng.internal.collections.ArrayIterator;
import org.testng.internal.collections.CloseableIterator;
import org.testng.internal.invokers.MethodInvocationHelper;
import org.testng.internal.invokers.ParameterHolder;
import org.testng.internal.invokers.ParameterHolder.ParameterOrigin;
import org.testng.internal.objects.Dispenser;
import org.testng.internal.objects.IObjectDispenser;
import org.testng.internal.objects.pojo.BasicAttributes;
import org.testng.internal.objects.pojo.CreationAttributes;
import org.testng.internal.reflect.DataProviderMethodMatcher;
import org.testng.internal.reflect.InjectableParameter;
import org.testng.internal.reflect.MethodMatcher;
import org.testng.internal.reflect.MethodMatcherContext;
import org.testng.internal.reflect.ReflectionRecipes;
import org.testng.internal.reflect.ResolvedParameters;
import org.testng.util.Strings;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;

/**
 * Builds the arguments for a test method, a configuration method, a {@code @Factory} method or the
 * constructor of a test class.
 *
 * <p>The values come from these places:
 *
 * <ul>
 *   <li>The {@code <parameter>} tags of testng.xml, and system properties with the same names.
 *   <li>The {@code @Optional} values.
 *   <li>Native injection, for types such as {@link ITestContext} and {@link Method}.
 *   <li>A data provider.
 *   <li>The {@link IParameterResolver}s of the suite.
 * </ul>
 */
public class Parameters {

  private static final List<Class<? extends Annotation>> annotationList =
      Arrays.asList(
          BeforeSuite.class,
          AfterSuite.class,
          BeforeTest.class,
          AfterTest.class,
          BeforeClass.class,
          AfterClass.class,
          BeforeGroups.class,
          AfterGroups.class,
          BeforeMethod.class,
          AfterMethod.class,
          Factory.class);

  private static final Map<String, List<Class<?>>> mapping = new HashMap<>();
  /*
           The types that native injection can give to each kind of method. The map below holds the
           same table.

           +--------------+--------------+---------+--------+----------+-------------+
           |  Annotation  | ITestContext | XmlTest | Method | Object[] | ITestResult |
           +--------------+--------------+---------+--------+----------+-------------+
           | BeforeSuite  | No           | No      | No     | No       | No          |
           +--------------+--------------+---------+--------+----------+-------------+
           | BeforeTest   | Yes          | Yes     | No     | No       | No          |
           +--------------+--------------+---------+--------+----------+-------------+
           | BeforeGroups | Yes          | Yes     | No     | No       | No          |
           +--------------+--------------+---------+--------+----------+-------------+
           | BeforeClass  | Yes          | Yes     | No     | No       | No          |
           +--------------+--------------+---------+--------+----------+-------------+
           | BeforeMethod | Yes          | Yes     | Yes    | Yes      | Yes         |
           +--------------+--------------+---------+--------+----------+-------------+
           | AfterSuite   | No           | No      | No     | No       | No          |
           +--------------+--------------+---------+--------+----------+-------------+
           | AfterTest    | Yes          | Yes     | No     | No       | No          |
           +--------------+--------------+---------+--------+----------+-------------+
           | AfterGroups  | Yes          | Yes     | No     | No       | No          |
           +--------------+--------------+---------+--------+----------+-------------+
           | AfterClass   | Yes          | Yes     | No     | No       | No          |
           +--------------+--------------+---------+--------+----------+-------------+
           | AfterMethod  | Yes          | Yes     | Yes    | Yes      | Yes         |
           +--------------+--------------+---------+--------+----------+-------------+
           | Test         | Yes          | Yes     | Yes    | No       | No          |
           +--------------+--------------+---------+--------+----------+-------------+
           | Factory      | Yes          | Yes     | No     | No       | No          |
           +--------------+--------------+---------+--------+----------+-------------+

  */
  static {
    List<Class<?>> ctxTest = Arrays.asList(ITestContext.class, XmlTest.class);
    List<Class<?>> beforeAfterMethod =
        Arrays.asList(
            ITestContext.class, XmlTest.class, Method.class, Object[].class, ITestResult.class);
    mapping.put(BeforeSuite.class.getSimpleName(), Collections.emptyList());
    mapping.put(AfterSuite.class.getSimpleName(), Collections.emptyList());

    mapping.put(BeforeTest.class.getSimpleName(), ctxTest);
    mapping.put(AfterTest.class.getSimpleName(), ctxTest);

    mapping.put(BeforeGroups.class.getSimpleName(), ctxTest);
    mapping.put(AfterGroups.class.getSimpleName(), ctxTest);

    mapping.put(BeforeClass.class.getSimpleName(), ctxTest);
    mapping.put(AfterClass.class.getSimpleName(), ctxTest);

    mapping.put(BeforeMethod.class.getSimpleName(), beforeAfterMethod);
    mapping.put(AfterMethod.class.getSimpleName(), beforeAfterMethod);
    mapping.put(
        Test.class.getSimpleName(), Arrays.asList(ITestContext.class, XmlTest.class, Method.class));
    mapping.put(Factory.class.getSimpleName(), ctxTest);
  }

  /**
   * Creates the arguments for a constructor of a test class, from the names that its
   * {@code @Parameters} annotation gives.
   *
   * @param ctor the constructor.
   * @param methodAnnotation the name of the annotation, for the error messages.
   * @param finder the annotation finder.
   * @param parameterNames the names of the testng.xml parameters, one for each parameter that
   *     TestNG does not inject.
   * @param params the testng.xml parameters.
   * @param xmlSuite the suite. Its file name is in the error messages.
   * @return the arguments.
   * @throws TestNGException when a parameter has no value and no {@code @Optional} value.
   */
  public static Object[] createInstantiationParameters(
      Constructor<?> ctor,
      String methodAnnotation,
      IAnnotationFinder finder,
      String[] parameterNames,
      Map<String, String> params,
      XmlSuite xmlSuite) {

    return createParametersForConstructor(
        ctor,
        ctor.getParameterTypes(),
        finder.findOptionalValues(ctor),
        methodAnnotation,
        parameterNames,
        new MethodParameters(params, Collections.emptyMap()),
        xmlSuite);
  }

  /**
   * Creates the arguments for a configuration method.
   *
   * @param m the configuration method.
   * @param params the testng.xml parameters.
   * @param parameterValues the arguments of the test method, or {@code null}. A parameter of type
   *     {@code Object[]} gets them.
   * @param currentTestMethod the test method that the configuration method runs for, for example
   *     for a {@code @BeforeMethod} method. It is {@code null} for a {@code @BeforeClass} method.
   * @param finder the annotation finder.
   * @param xmlSuite the suite. Its file name is in the error messages.
   * @param ctx the test context.
   * @param testResult the result of the test method, or {@code null}.
   * @return the arguments.
   * @throws TestNGException when a parameter cannot get a value.
   */
  public static Object[] createConfigurationParameters(
      Method m,
      Map<String, String> params,
      Object @Nullable [] parameterValues,
      @Nullable ITestNGMethod currentTestMethod,
      IAnnotationFinder finder,
      XmlSuite xmlSuite,
      ITestContext ctx,
      @Nullable ITestResult testResult) {
    Method currentTestMeth =
        currentTestMethod != null ? currentTestMethod.getConstructorOrMethod().getMethod() : null;

    Map<String, String> methodParams =
        currentTestMethod != null
            ? currentTestMethod.findMethodParameters(ctx.getCurrentXmlTest())
            : Collections.emptyMap();

    Class<? extends Annotation> annotation = retrieveConfigAnnotation(m);
    String name = annotation == null ? "" : annotation.getSimpleName();

    return createParameters(
        new ConstructorOrMethod(m),
        new MethodParameters(
            params, methodParams, parameterValues, currentTestMeth, ctx, testResult),
        finder,
        xmlSuite,
        name,
        ResolvedParameters.none());
  }

  private static @Nullable Class<? extends Annotation> retrieveConfigAnnotation(Method m) {
    return annotationList.stream()
        .filter(annotation -> m.getAnnotation(annotation) != null)
        .findAny()
        .orElse(null);
  }

  private static Object[] createParametersForConstructor(
      Constructor<?> constructor,
      Class<?>[] parameterTypes,
      String[] optionalValues,
      String methodAnnotation,
      String[] parameterNames,
      MethodParameters params,
      XmlSuite xmlSuite) {
    if (parameterTypes.length == 0) {
      return new Object[0];
    }

    checkParameterTypes(constructor.getName(), parameterTypes, methodAnnotation, parameterNames);
    List<Object> vResult = new ArrayList<>();

    if (canInject(methodAnnotation)) {
      Parameter[] paramsArray = ReflectionRecipes.getConstructorParameters(constructor);
      Object[] inject =
          ReflectionRecipes.inject(
              paramsArray,
              InjectableParameter.Assistant.ALL_INJECTS,
              new Object[0],
              constructor,
              params.context,
              params.testResult);
      if (inject != null) {
        vResult.addAll(Arrays.asList(inject));
      }
    }
    List<Object> consParams =
        createParams(
            constructor.getName(),
            "constructor",
            methodAnnotation,
            parameterTypes,
            optionalValues,
            parameterNames,
            params,
            xmlSuite);
    vResult.addAll(consParams);

    return vResult.toArray(new Object[0]);
  }

  private static List<Object> createParams(
      String name,
      String prefix,
      String methodAnnotation,
      Class<?>[] parameterTypes,
      String[] optionalValues,
      String[] parameterNames,
      MethodParameters params,
      XmlSuite xmlSuite) {
    List<Object> vResult = new ArrayList<>();
    if (optionalValues.length != parameterNames.length) {
      FilteredParameterTypes filterOutResult =
          filterOutInjectedTypesFromOptionalValues(parameterTypes, optionalValues);
      optionalValues = filterOutResult.getOptionalValues();
      parameterTypes = filterOutResult.getParameterTypes();
    }
    if (parameterNames.length == 0 && optionalValues.length > 0) {
      for (int i = 0; i < parameterTypes.length; i++) {
        vResult.add(PropertyUtils.convertType(parameterTypes[i], optionalValues[i], ""));
      }
      return vResult;
    }

    for (int i = 0; i < parameterNames.length; i++) {
      String p = parameterNames[i];
      String value = System.getProperty(p, params.xmlParameters.get(p));
      if (null == value) {
        if (optionalValues != null) {
          value = optionalValues[i];
        }
        if (null == value) {
          throw new TestNGException(
              "Parameter '"
                  + p
                  + "' is required by "
                  + methodAnnotation
                  + " on "
                  + prefix
                  + " "
                  + name
                  + " but has not been marked @Optional or defined\n"
                  + (xmlSuite.getFileName() != null ? "in " + xmlSuite.getFileName() : ""));
        }
      }
      vResult.add(PropertyUtils.convertType(parameterTypes[i], value, p));
    }
    return vResult;
  }

  /**
   * Leaves out each parameter of a type that TestNG injects, with its optional value.
   *
   * @param parameterTypes the parameter types.
   * @param optionalValues the {@code @Optional} values, one for each parameter.
   * @return the types and the optional values that TestNG does not supply itself.
   */
  static FilteredParameterTypes filterOutInjectedTypesFromOptionalValues(
      Class<?>[] parameterTypes, String[] optionalValues) {
    return filterOut(
        parameterTypes, optionalValues, i -> INJECTED_TYPES.contains(parameterTypes[i]));
  }

  /**
   * Leaves out each position that {@code drop} accepts, from the parameter types and from the
   * optional values. The annotation finder gives one optional value for each parameter. So the two
   * arrays must lose the same positions, or a value no longer belongs to its type.
   */
  private static FilteredParameterTypes filterOut(
      Class<?>[] parameterTypes, String[] optionalValues, IntPredicate drop) {
    List<Class<?>> keptTypes = new ArrayList<>(parameterTypes.length);
    List<String> keptOptionalValues = new ArrayList<>(optionalValues.length);
    for (int i = 0; i < parameterTypes.length; i++) {
      if (drop.test(i)) {
        continue;
      }
      keptTypes.add(parameterTypes[i]);
      keptOptionalValues.add(optionalValues[i]);
    }
    return new FilteredParameterTypes(
        keptTypes.toArray(new Class<?>[0]), keptOptionalValues.toArray(new String[0]));
  }

  /** The parameter types and the optional values that are left after a filter. */
  static final class FilteredParameterTypes {
    private final Class<?>[] parameterTypes;
    private final String[] optionalValues;

    private FilteredParameterTypes(Class<?>[] parameterTypes, String[] optionalValues) {
      this.parameterTypes = parameterTypes;
      this.optionalValues = optionalValues;
    }

    Class<?>[] getParameterTypes() {
      return parameterTypes;
    }

    String[] getOptionalValues() {
      return optionalValues;
    }
  }

  private static boolean areAllOptionalValuesNull(String[] optionalValues) {
    if (optionalValues == null || optionalValues.length == 0) {
      return true;
    }
    boolean isNull = true;
    for (String optionalValue : optionalValues) {
      if (optionalValue != null) {
        isNull = false;
        break;
      }
    }
    return isNull;
  }

  /**
   * Creates the arguments for a method. A value comes from a system property, from testng.xml, from
   * an {@code @Optional} value, or from native injection.
   */
  private static Object[] createParametersForMethod(
      ConstructorOrMethod method,
      Class<?>[] parameterTypes,
      String[] optionalValues,
      String methodAnnotation,
      String[] parameterNames,
      MethodParameters params,
      XmlSuite xmlSuite,
      ResolvedParameters resolved) {
    if (parameterTypes.length == 0) {
      return new Object[0];
    }

    // TestNG does not inject a parameter that a resolver owns, and testng.xml does not supply it.
    // So leave it out before the two checks below. The native injection check would reject it, and
    // the lookup would find a value for it that nothing uses.
    FilteredParameterTypes unresolved =
        filterOutResolvedParameters(method, parameterTypes, optionalValues, resolved);

    // Read the optional values of the same parameters that the check reads. An @Optional on a
    // parameter that a resolver owns says nothing about the others. With the full array, the check
    // would not run for them. Without a resolver, the two arrays are the same.
    if (areAllOptionalValuesNull(unresolved.getOptionalValues())) {
      checkParameterTypes(
          method.getName(), unresolved.getParameterTypes(), methodAnnotation, parameterNames);
    }
    List<Object> vResult = new ArrayList<>();

    List<Object> consParams =
        createParams(
            method.getName(),
            "method",
            methodAnnotation,
            unresolved.getParameterTypes(),
            unresolved.getOptionalValues(),
            parameterNames,
            params,
            xmlSuite);
    if (canInject(methodAnnotation)) {
      Parameter[] paramsArray = extractParameters(method);
      Object[] inject =
          ReflectionRecipes.inject(
              paramsArray,
              InjectableParameter.Assistant.ALL_INJECTS,
              consParams.toArray(new Object[0]),
              params.currentTestMethod,
              params.context,
              params.testResult);
      if (inject != null) {
        vResult.addAll(Arrays.asList(inject));
      }
    } else {
      vResult.addAll(consParams);
    }
    return vResult.toArray(new Object[0]);
  }

  /**
   * Leaves out each parameter that an {@link IParameterResolver} owns, with its optional value. The
   * resolver gives its value. So the native injection rules do not apply to it, and TestNG does not
   * look for it in testng.xml. That is why a test method can have such a parameter without a data
   * provider.
   *
   * <p>Without a resolver, it returns the two arrays as they are, and does not read the method
   * again.
   */
  private static FilteredParameterTypes filterOutResolvedParameters(
      ConstructorOrMethod method,
      Class<?>[] parameterTypes,
      String[] optionalValues,
      ResolvedParameters resolved) {
    if (resolved.isEmpty()) {
      return new FilteredParameterTypes(parameterTypes, optionalValues);
    }
    Parameter[] parameters = extractParameters(method);
    return filterOut(parameterTypes, optionalValues, i -> resolved.owns(parameters[i]));
  }

  private static Parameter[] extractParameters(ConstructorOrMethod method) {
    if (method.getMethod() != null) {
      return ReflectionRecipes.getMethodParameters(method.getMethod());
    }
    return ReflectionRecipes.getConstructorParameters(method.requireConstructor());
  }

  /**
   * The name of the {@code @Test} annotation, as {@code handleParameters} and its callers write it.
   */
  public static final String TEST_ANNOTATION = "@" + Test.class.getSimpleName();

  private static boolean canInject(String annotation) {
    return !TEST_ANNOTATION.equalsIgnoreCase(annotation);
  }

  private static final List<Class<?>> INJECTED_TYPES =
      Arrays.asList(
          ITestContext.class, ITestResult.class, XmlTest.class, Method.class, Object[].class);

  private static void checkParameterTypes(
      String methodName,
      Class<?>[] parameterTypes,
      String methodAnnotation,
      String[] parameterNames) {
    int totalLength = parameterTypes.length;
    for (Class<?> parameterType : parameterTypes) {
      if (INJECTED_TYPES.contains(parameterType)) {
        totalLength--;
      }
    }
    if (parameterNames.length == 0) {
      // The names usually come from @Parameters. Without them, TestNG must inject each parameter.
      // So each type must be one that TestNG can inject into this kind of method.
      boolean invalid = (totalLength != 0) || !validParameters(methodAnnotation, parameterTypes);
      if (invalid) {
        String annotation = methodAnnotation;
        if (!methodAnnotation.startsWith("@")) {
          annotation = "@" + methodAnnotation;
        }
        String errPrefix;
        if (mapping.containsKey(methodAnnotation)) {
          boolean nativeInjectionUnsupported = mapping.get(methodAnnotation).isEmpty();
          if (nativeInjectionUnsupported) {
            errPrefix =
                "Native Injection is NOT supported for @"
                    + methodAnnotation
                    + " annotated "
                    + methodName;
          } else {
            errPrefix =
                "Can inject only one of "
                    + prettyFormat(mapping.get(methodAnnotation))
                    + " into a "
                    + annotation
                    + " annotated "
                    + methodName;
          }
        } else {
          errPrefix =
              "Cannot inject "
                  + annotation
                  + " annotated Method ["
                  + methodName
                  + "] with "
                  + Arrays.toString(parameterTypes);
        }
        throw new TestNGException(
            errPrefix
                + ".\nFor more information on native dependency injection please refer to "
                + "https://testng.org/#_dependency_injection");
      }
    }

    if (parameterNames.length != totalLength) {
      throw new TestNGException(
          "Method "
              + methodName
              + " requires "
              + parameterTypes.length
              + " parameters but "
              + parameterNames.length
              + " were supplied in the "
              + methodAnnotation
              + " annotation.");
    }
  }

  private static boolean validParameters(String methodAnnotation, Class<?>[] parameterTypes) {
    List<Class<?>> localMapping = mapping.get(methodAnnotation.replace("@", ""));
    if (localMapping == null) {
      return false;
    }
    for (Class<?> parameterType : parameterTypes) {
      if (!localMapping.contains(parameterType)) {
        return false;
      }
    }
    return true;
  }

  private static String prettyFormat(List<Class<?>> classes) {
    StringBuilder builder = new StringBuilder("<");
    if (classes.size() == 1) {
      builder.append(classes.get(0));
    } else {
      int length = classes.size();
      for (int i = 0; i < length - 1; i++) {
        builder.append(classes.get(i).getSimpleName()).append(", ");
      }
      builder.append(classes.get(length - 1).getSimpleName());
    }
    builder.append(">");
    return builder.toString();
  }

  private static @Nullable IDataProviderMethod findDataProvider(
      ITestObjectFactory objectFactory,
      @Nullable Object instance,
      ITestClass clazz,
      ConstructorOrMethod m,
      IAnnotationFinder finder,
      @Nullable ITestContext context) {
    IDataProviderMethod result = null;

    IDataProvidable dp = findDataProviderInfo(clazz, m, finder);
    if (dp != null) {
      String dataProviderName = dp.getDataProvider();
      Class<?> dataProviderClass = dp.getDataProviderClass();
      boolean isDynamicDataProvider =
          dataProviderClass == null && !dp.getDataProviderDynamicClass().isEmpty();
      if (isDynamicDataProvider) {
        try {
          dataProviderClass = new DataProviderLoader().loadClazz(dp.getDataProviderDynamicClass());
        } catch (ClassNotFoundException e) {
          throw new TestNGException("Dynamic data provider class %s not found", e);
        }
      }

      if (!Utils.isStringEmpty(dataProviderName)) {
        result =
            findDataProvider(
                objectFactory,
                instance,
                clazz,
                finder,
                dataProviderName,
                dataProviderClass,
                isDynamicDataProvider,
                context);

        if (null == result) {
          throw new TestNGException(
              "Method "
                  + m
                  + " requires a @DataProvider named : "
                  + dataProviderName
                  + (dataProviderClass != null ? " in class " + dataProviderClass.getName() : ""));
        }
      }
    }

    return result;
  }

  /**
   * Finds the annotation that names the data provider and its class. It looks in this order:
   *
   * <ol>
   *   <li>{@code @Factory} on a constructor.
   *   <li>{@code @Test} on the method, with the values of a {@code @Test} on the class as defaults.
   *   <li>{@code @Factory} on the method.
   *   <li>{@code @Test} on the class.
   * </ol>
   */
  private static @Nullable IDataProvidable findDataProviderInfo(
      ITestClass clazz, ConstructorOrMethod m, IAnnotationFinder finder) {
    if (m.getMethod() == null) {
      // @Factory(dataProvider) on a constructor
      return AnnotationHelper.findFactory(finder, m.requireConstructor());
    }

    // @Test(dataProvider) on a method
    ITestAnnotation result = AnnotationHelper.findTest(finder, m.getMethod());
    if (result != null) {
      // A @Test on the class can name a data provider too.
      ITestAnnotation classLevel = AnnotationHelper.findTest(finder, clazz.getRealClass());
      if (classLevel == null) {
        return result;
      }
      return merge(result, classLevel);
    }
    // @Factory(dataProvider) on a method
    IFactoryAnnotation factory = AnnotationHelper.findFactory(finder, m.getMethod());
    if (factory != null) {
      return factory;
    }
    // @Test(dataProvider) on a class
    return AnnotationHelper.findTest(finder, clazz.getRealClass());
  }

  private static IDataProvidable merge(ITestAnnotation methodLevel, ITestAnnotation classLevel) {
    // The @Test on the class names no data provider, so the method keeps its own values.
    if (isDataProviderClassEmpty(classLevel) && isDataProviderNameEmpty(classLevel)) {
      return methodLevel;
    }

    String dataProvider =
        Strings.isNullOrEmpty(methodLevel.getDataProvider())
                && Strings.isNotNullAndNotEmpty(classLevel.getDataProvider())
            ? classLevel.getDataProvider()
            : methodLevel.getDataProvider();

    Class<?> dataProviderClass =
        isDataProviderClassEmpty(methodLevel) && !isDataProviderClassEmpty(classLevel)
            ? classLevel.getDataProviderClass()
            : methodLevel.getDataProviderClass();

    String dataProviderDynamicClass =
        isDynamicDataProviderClassEmpty(methodLevel) && !isDynamicDataProviderClassEmpty(classLevel)
            ? classLevel.getDataProviderDynamicClass()
            : methodLevel.getDataProviderDynamicClass();

    return new ImmutableDataProvidable(dataProvider, dataProviderClass, dataProviderDynamicClass);
  }

  private static boolean isDataProviderClassEmpty(ITestAnnotation annotation) {
    return annotation.getDataProviderClass() == null
        || Object.class.equals(annotation.getDataProviderClass());
  }

  private static boolean isDynamicDataProviderClassEmpty(ITestAnnotation annotation) {
    return annotation.getDataProviderDynamicClass().isEmpty();
  }

  private static boolean isDataProviderNameEmpty(ITestAnnotation annotation) {
    return Strings.isNullOrEmpty(annotation.getDataProvider());
  }

  /**
   * Finds the {@code @DataProvider} method with the name {@code name}.
   *
   * <p>It searches {@code dataProviderClass}, unless that is {@code null} or the test class is
   * abstract. Then it searches the test class. A data provider method that is not static needs an
   * instance. In {@code dataProviderClass}, TestNG creates one. In the test class, it uses {@code
   * instance}, or tries to create one.
   *
   * @return the data provider, or {@code null} when there is none.
   * @throws TestNGException when two data providers have the name.
   */
  private static @Nullable IDataProviderMethod findDataProvider(
      ITestObjectFactory objectFactory,
      @Nullable Object instance,
      ITestClass clazz,
      IAnnotationFinder finder,
      String name,
      @Nullable Class<?> dataProviderClass,
      boolean isDynamicDataProvider,
      @Nullable ITestContext context) {
    IDataProviderMethod result = null;

    Class<?> cls = clazz.getRealClass();
    boolean shouldBeStatic = false;
    boolean isDataProviderClassAbstract = Modifier.isAbstract(cls.getModifiers());
    if (dataProviderClass != null && !isDataProviderClassAbstract) {
      cls = dataProviderClass;
      shouldBeStatic = true;
    }

    for (Method m : ClassHelper.getAvailableMethods(cls)) {
      IDataProviderAnnotation dp = finder.findAnnotation(m, IDataProviderAnnotation.class);
      if (dp == null || !name.equals(getDataProviderName(dp, m))) {
        continue;
      }
      Object instanceToUse = instance;
      if (shouldBeStatic && (m.getModifiers() & Modifier.STATIC) == 0) {
        IObjectDispenser dispenser = Dispenser.newInstance(objectFactory);
        BasicAttributes basic = new BasicAttributes(clazz, dataProviderClass);
        CreationAttributes attributes = new CreationAttributes(context, basic, null);
        instanceToUse = dispenser.dispense(attributes);
      }
      // A method that is not static needs an instance. When there is none, try to create one.
      if ((m.getModifiers() & Modifier.STATIC) == 0 && instanceToUse == null) {
        try {
          instanceToUse = objectFactory.newInstance(cls);
        } catch (TestNGException ignored) {
        }
      }

      if (result != null) {
        throw new TestNGException("Found two providers called '" + name + "' on " + cls);
      }

      if (isDynamicDataProvider) {
        result = new DataProviderMethodRemovable(instanceToUse, m, dp);
      } else {
        result = new DataProviderMethod(instanceToUse, m, dp);
      }
    }

    return result;
  }

  private static String getDataProviderName(IDataProviderAnnotation dp, Method m) {
    return Strings.isNullOrEmpty(dp.getName()) ? m.getName() : dp.getName();
  }

  private static String[] extractOptionalValues(
      IAnnotationFinder finder, ConstructorOrMethod consMethod) {
    if (consMethod.getMethod() != null) {
      return finder.findOptionalValues(consMethod.getMethod());
    }
    return finder.findOptionalValues(consMethod.requireConstructor());
  }

  private static Object[] createParameters(
      ConstructorOrMethod m,
      MethodParameters params,
      IAnnotationFinder finder,
      XmlSuite xmlSuite,
      String atName,
      ResolvedParameters resolved) {
    List<Object> result = new ArrayList<>();
    String[] extraOptionalValues = extractOptionalValues(finder, m);

    Object[] extraParameters;
    // The @Parameters annotation gives the names of the testng.xml parameters.
    IParametersAnnotation annotation = finder.findAnnotation(m, IParametersAnnotation.class);
    Class<?>[] types = m.getParameterTypes();
    if (null != annotation) {
      String[] parameterNames = annotation.getValue();
      extraParameters =
          createParametersForMethod(
              m, types, extraOptionalValues, atName, parameterNames, params, xmlSuite, resolved);
    }

    // Without @Parameters, the values come from native injection and @Optional.
    else {
      extraParameters =
          createParametersForMethod(
              m, types, extraOptionalValues, atName, new String[0], params, xmlSuite, resolved);
    }

    Collections.addAll(result, extraParameters);

    // A parameter of type Object[] gets the parameter values. Count its position among the
    // parameters in the list. A parameter that a resolver owns is not in the list, so do not count
    // its position.
    Parameter[] declared = resolved.isEmpty() ? null : extractParameters(m);
    int slot = 0;
    for (int i = 0; i < types.length; i++) {
      if (declared != null && resolved.owns(declared[i])) {
        continue;
      }
      if (Object[].class.equals(types[i])) {
        result.add(slot, params.parameterValues);
      }
      slot++;
    }

    return result.toArray(new Object[0]);
  }

  /**
   * Finds the arguments of a {@code @Test} method, with no {@link IParameterResolver}. See {@link
   * #handleParameters(ITestObjectFactory, ITestNGMethod, Map, Object, MethodParameters, XmlSuite,
   * IAnnotationFinder, Object, DataProviderHolder, String, Collection)}.
   */
  public static ParameterHolder handleParameters(
      ITestObjectFactory objectFactory,
      ITestNGMethod testMethod,
      Map<String, String> allParameterNames,
      @Nullable Object instance,
      MethodParameters methodParams,
      XmlSuite xmlSuite,
      IAnnotationFinder annotationFinder,
      @Nullable Object fedInstance,
      DataProviderHolder holder) {
    return handleParameters(
        objectFactory,
        testMethod,
        allParameterNames,
        instance,
        methodParams,
        xmlSuite,
        annotationFinder,
        fedInstance,
        holder,
        TEST_ANNOTATION);
  }

  /**
   * Finds the arguments of a method, with no {@link IParameterResolver}. See {@link
   * #handleParameters(ITestObjectFactory, ITestNGMethod, Map, Object, MethodParameters, XmlSuite,
   * IAnnotationFinder, Object, DataProviderHolder, String, Collection)}.
   */
  public static ParameterHolder handleParameters(
      ITestObjectFactory objectFactory,
      ITestNGMethod testMethod,
      Map<String, String> allParameterNames,
      @Nullable Object instance,
      MethodParameters methodParams,
      XmlSuite xmlSuite,
      IAnnotationFinder annotationFinder,
      @Nullable Object fedInstance,
      DataProviderHolder holder,
      String annotationName) {
    return handleParameters(
        objectFactory,
        testMethod,
        allParameterNames,
        instance,
        methodParams,
        xmlSuite,
        annotationFinder,
        fedInstance,
        holder,
        annotationName,
        Collections.emptyList());
  }

  /**
   * Finds the arguments of a method.
   *
   * <ul>
   *   <li>With a data provider, each row of the data provider is the arguments of one invocation.
   *   <li>Without one, there is one invocation. Its arguments come from testng.xml,
   *       {@code @Optional} values and native injection.
   * </ul>
   *
   * <p>A resolver can own a parameter of a {@code @Test} method. Then the native injection rules do
   * not apply to that parameter, and later the data provider row does not count it.
   *
   * @param objectFactory creates the instances that a data provider needs.
   * @param testMethod the method.
   * @param allParameterNames receives the names of the parameters.
   * @param instance the test instance, or {@code null}. A data provider that is not static runs on
   *     it.
   * @param methodParams the testng.xml parameters and the test context.
   * @param xmlSuite the suite. Its file name is in the error messages.
   * @param annotationFinder the annotation finder.
   * @param fedInstance the object for a data provider parameter with {@code @TestInstance}, or
   *     {@code null}.
   * @param holder the data provider listeners and interceptors.
   * @param annotationName the name of the annotation of the method, for example {@link
   *     #TEST_ANNOTATION}.
   * @param parameterResolvers the resolvers of the suite of the method.
   * @return the arguments, one row for each invocation.
   * @throws TestNGException when the data provider is not found, or when a parameter has no value.
   */
  public static ParameterHolder handleParameters(
      ITestObjectFactory objectFactory,
      ITestNGMethod testMethod,
      Map<String, String> allParameterNames,
      @Nullable Object instance,
      MethodParameters methodParams,
      XmlSuite xmlSuite,
      IAnnotationFinder annotationFinder,
      @Nullable Object fedInstance,
      DataProviderHolder holder,
      String annotationName,
      Collection<IParameterResolver> parameterResolvers) {
    // With a @DataProvider, the method has one set of arguments for each row.
    final IDataProviderMethod dataProviderMethod =
        findDataProvider(
            objectFactory,
            instance,
            Utils.requireTestClassOf(testMethod),
            testMethod.getConstructorOrMethod(),
            annotationFinder,
            methodParams.context);
    ParameterOrigin origin;

    if (null != dataProviderMethod) {
      if (testMethod instanceof TestNGMethod) {
        ((TestNGMethod) testMethod).setDataProviderMethod(dataProviderMethod);
      }
      int parameterCount = testMethod.getConstructorOrMethod().getParameterTypes().length;

      for (int i = 0; i < parameterCount; i++) {
        String n = "param" + i;
        allParameterNames.put(n, n);
      }
      Class<?> retryClass = dataProviderMethod.retryUsing();
      boolean shouldRetry;
      IRetryDataProvider retry = null;
      if (!retryClass.equals(IRetryDataProvider.DisableDataProviderRetries.class)) {
        IObjectDispenser dispenser = Dispenser.newInstance(objectFactory);
        BasicAttributes basic = new BasicAttributes(testMethod.getTestClass(), retryClass);
        CreationAttributes attributes = new CreationAttributes(methodParams.context, basic, null);
        retry =
            (IRetryDataProvider)
                Objects.requireNonNull(
                    dispenser.dispense(attributes),
                    "could not instantiate the data provider retry analyzer");
      }

      CloseableIterator<Object @Nullable []> initParams = null;
      RuntimeException thrownException;
      do {

        for (IDataProviderListener dataProviderListener : holder.getListeners()) {
          dataProviderListener.beforeDataProviderExecution(
              dataProviderMethod, testMethod, methodParams.context);
        }

        try {
          initParams =
              MethodInvocationHelper.invokeDataProvider(
                  dataProviderMethod
                      .getInstance(), /* a test instance or null if the data provider is static*/
                  Objects.requireNonNull(
                      dataProviderMethod.getMethod(),
                      "the data provider still holds its method while it yields rows"),
                  testMethod,
                  Objects.requireNonNull(
                      methodParams.context,
                      "a data provider is invoked from inside a test context"),
                  fedInstance,
                  annotationFinder);
          shouldRetry = false;
          thrownException = null;
        } catch (RuntimeException e) {
          for (IDataProviderListener each : holder.getListeners()) {
            each.onDataProviderFailure(testMethod, methodParams.context, e);
          }
          if (retry != null) {
            shouldRetry = retry.retry(dataProviderMethod);
            thrownException = e;
          } else {
            throw e;
          }
        }
      } while (shouldRetry);

      if (thrownException != null) {
        // This happens only when the data provider failed, and its retry analyzer then said not to
        // try again. The loop has stopped, but the test must still fail.
        throw thrownException;
      }

      // Keep the source that can be closed, before FilteredParameters and the interceptors wrap it.
      // Then TestNG can close it later. That is so also when the listeners, the filter or an
      // interceptor below throws before a ParameterHolder takes the source.
      CloseableIterator<Object @Nullable []> closeableSource =
          Objects.requireNonNull(initParams, "the data provider produced no iterator");
      try {
        for (IDataProviderListener dataProviderListener : holder.getListeners()) {
          dataProviderListener.afterDataProviderExecution(
              dataProviderMethod, testMethod, methodParams.context);
        }

        // Hide the rows that the invocation numbers and the indices of the data provider leave out.
        // When both lists are empty, each row stays.
        final List<Integer> allIndices = new ArrayList<>();
        allIndices.addAll(testMethod.getInvocationNumbers());
        allIndices.addAll(dataProviderMethod.getIndices());

        Iterator<Object @Nullable []> filteredParameters =
            new FilteredParameters(
                closeableSource, testMethod, dataProviderMethod.getName(), allIndices);

        testMethod.setMoreInvocationChecker(filteredParameters::hasNext);
        for (IDataProviderInterceptor interceptor : holder.getInterceptors()) {
          filteredParameters =
              interceptor.intercept(
                  filteredParameters, dataProviderMethod, testMethod, methodParams.context);
        }

        if (dataProviderMethod instanceof DataProviderMethodRemovable) {
          ((DataProviderMethodRemovable) dataProviderMethod).setMethod(null);
          ((DataProviderMethodRemovable) dataProviderMethod).setInstance(null);
          if (testMethod instanceof TestNGMethod) {
            ((TestNGMethod) testMethod).setDataProviderMethod(null);
          }
        }

        return new ParameterHolder(
            filteredParameters,
            ParameterOrigin.ORIGIN_DATA_PROVIDER,
            dataProviderMethod,
            closeableSource);
      } catch (RuntimeException | Error e) {
        // No ParameterHolder has the source, so nothing else closes it. Close it here, so that a
        // data provider that returns a Stream does not leak it.
        closeableSource.close();
        throw e;
      }
    } else if (methodParams.xmlParameters.isEmpty()) {
      origin = ParameterOrigin.NATIVE;
    } else {
      origin = ParameterOrigin.ORIGIN_XML;
    }
    // Without a data provider, there is one set of arguments, from testng.xml.
    allParameterNames.putAll(methodParams.xmlParameters);
    Object[][] allParameterValuesArray = new Object[1][];
    allParameterValuesArray[0] =
        createParameters(
            testMethod.getConstructorOrMethod(),
            methodParams,
            annotationFinder,
            xmlSuite,
            annotationName,
            resolvedParameters(
                testMethod, methodParams.context, annotationName, parameterResolvers));

    // Record the number of invocations. TestNG needs it later, to call @AfterGroups at the right
    // time.
    testMethod.setParameterInvocationCount(allParameterValuesArray.length);
    Iterator<Object @Nullable []> parameters = new ArrayIterator(allParameterValuesArray);

    return new ParameterHolder(parameters, origin, null);
  }

  /**
   * Returns the arguments for {@code method}: the values of the data provider row, and the values
   * that TestNG injects by type. A parameter with {@code @NoInjection} gets no injected value.
   *
   * @param parameterValues the values of a data provider row.
   * @param method the method to call.
   * @param context the test context.
   * @return the arguments.
   * @deprecated since 7.13.0. This form does not know the {@link IParameterResolver}s of the run.
   *     So the data provider row must also supply a parameter that a resolver owns, and the call
   *     fails when the row is too short. Use {@link #injectParameters(Object[], ITestNGMethod,
   *     ITestContext, Collection)}, as TestNG does.
   */
  @Deprecated
  public static Object[] injectParameters(
      Object[] parameterValues, Method method, ITestContext context) throws TestNGException {
    MethodMatcherContext matcherContext =
        new MethodMatcherContext(method, parameterValues, context, null);
    final MethodMatcher matcher = new DataProviderMethodMatcher(matcherContext);
    return matcher.getConformingArguments();
  }

  /**
   * Returns the arguments for an invocation that TestNG reports but does not run. A position that a
   * resolver owns holds {@code null}. No resolver runs, because nothing would use what it creates.
   *
   * @param parameterValues the values of a data provider row, or an empty array without one.
   * @param testMethod the test method that TestNG reports.
   * @param context the test context.
   * @param parameterResolvers the resolvers of the suite of the method.
   * @return the arguments.
   */
  public static Object[] parametersForReporting(
      Object[] parameterValues,
      ITestNGMethod testMethod,
      ITestContext context,
      Collection<IParameterResolver> parameterResolvers)
      throws TestNGException {
    Method method = testMethod.getConstructorOrMethod().requireMethod();
    ResolvedParameters placeholders =
        ResolvedParameters.placeholders(
            ReflectionRecipes.getMethodParameters(method), testMethod, context, parameterResolvers);
    MethodMatcherContext matcherContext =
        new MethodMatcherContext(method, parameterValues, context, null, placeholders);
    return new DataProviderMethodMatcher(matcherContext).getConformingArguments();
  }

  /**
   * Returns the arguments for {@code testMethod}, as {@link #injectParameters(Object[], Method,
   * ITestContext)} does. A parameter that a resolver owns does not take a value from the row. The
   * resolver gives its value, at the position of the parameter.
   *
   * @param parameterValues the values of a data provider row, or an empty array without one.
   * @param testMethod the test method to call.
   * @param context the test context.
   * @param parameterResolvers the resolvers of the suite of the method.
   * @return the arguments.
   */
  public static Object[] injectParameters(
      Object[] parameterValues,
      ITestNGMethod testMethod,
      ITestContext context,
      Collection<IParameterResolver> parameterResolvers)
      throws TestNGException {
    Method method = testMethod.getConstructorOrMethod().requireMethod();
    ResolvedParameters resolved =
        ResolvedParameters.of(
            ReflectionRecipes.getMethodParameters(method), testMethod, context, parameterResolvers);
    MethodMatcherContext matcherContext =
        new MethodMatcherContext(method, parameterValues, context, null, resolved);
    final MethodMatcher matcher = new DataProviderMethodMatcher(matcherContext);
    return matcher.getConformingArguments();
  }

  /**
   * Asks the resolvers again for the positions that they own, for a retry that uses the same row.
   * {@link IParameterResolver#resolveParameter} runs once for each invocation, and a retry is a new
   * invocation. The injected values and the values of the data provider do not change.
   *
   * @param parameterValues the arguments of the attempt before, one for each parameter.
   * @param testMethod the test method.
   * @param context the test context.
   * @param parameterResolvers the resolvers of the suite of the method.
   * @return the same array when no resolver owns a parameter. Otherwise, a copy with new values at
   *     the positions that the resolvers own.
   */
  public static Object[] resolveAgain(
      Object[] parameterValues,
      ITestNGMethod testMethod,
      ITestContext context,
      Collection<IParameterResolver> parameterResolvers) {
    Method method = testMethod.getConstructorOrMethod().requireMethod();
    Parameter[] parameters = ReflectionRecipes.getMethodParameters(method);
    ResolvedParameters resolved =
        ResolvedParameters.of(parameters, testMethod, context, parameterResolvers);
    if (resolved.isEmpty()) {
      return parameterValues;
    }
    // Use a list, as native injection does. The type of a row says that its elements are not null,
    // but a data provider or a resolver can give null.
    List<Object> refreshed = new ArrayList<>(Arrays.asList(parameterValues));
    for (int i = 0; i < parameters.length; i++) {
      if (resolved.owns(parameters[i])) {
        refreshed.set(i, resolved.resolve(parameters[i]));
      }
    }
    return refreshed.toArray(new Object[0]);
  }

  /**
   * Returns the parameters that a resolver owns on a {@code @Test} method. A resolver owns no
   * parameter of a configuration method, a {@code @Factory} method or a constructor. It owns none
   * either without a test context, or when TestNG cannot read the method.
   */
  private static ResolvedParameters resolvedParameters(
      ITestNGMethod testMethod,
      @Nullable ITestContext context,
      String annotationName,
      Collection<IParameterResolver> parameterResolvers) {
    Method method = testMethod.getConstructorOrMethod().getMethod();
    if (context == null || method == null || canInject(annotationName)) {
      return ResolvedParameters.none();
    }
    return ResolvedParameters.of(
        ReflectionRecipes.getMethodParameters(method), testMethod, context, parameterResolvers);
  }

  /**
   * The values that TestNG uses to build the arguments of one method:
   *
   * <ul>
   *   <li>The testng.xml parameters.
   *   <li>The arguments of the test method, for a configuration method.
   *   <li>The test method, the test context and the test result.
   * </ul>
   */
  public static class MethodParameters {
    private final Map<String, String> xmlParameters;
    private final @Nullable Method currentTestMethod;
    private final @Nullable ITestContext context;
    private final Object @Nullable [] parameterValues;
    private final @Nullable ITestResult testResult;

    /**
     * Creates the object with testng.xml parameters only.
     *
     * @param params the parameters of the {@code <suite>} and the {@code <test>}.
     * @param methodParams the parameters for the method. A name here wins over the same name in
     *     {@code params}.
     */
    public MethodParameters(Map<String, String> params, Map<String, String> methodParams) {
      this(params, methodParams, null, null, null, null);
    }

    /**
     * Creates the object for a test method. It reads the parameters for the method from the current
     * {@code <test>} of {@code context}.
     *
     * @param params the parameters of the {@code <suite>} and the {@code <test>}.
     * @param testNGMethod the test method.
     * @param context the test context.
     * @return the new object.
     */
    public static MethodParameters newInstance(
        Map<String, String> params, ITestNGMethod testNGMethod, ITestContext context) {
      Map<String, String> methodParams =
          testNGMethod.findMethodParameters(context.getCurrentXmlTest());
      Method method = testNGMethod.getConstructorOrMethod().getMethod();
      return new MethodParameters(params, methodParams, null, method, context, null);
    }

    /**
     * Merges {@code params} and {@code methodParams} into one map, and keeps the other values.
     *
     * @param params the parameters of the {@code <suite>} and the {@code <test>}.
     * @param methodParams the parameters for the method, from its {@code <class>} and {@code
     *     <include>} tags. A name here wins over the same name in {@code params}.
     * @param pv the arguments of the test method, or {@code null}.
     * @param m the test method, or {@code null}.
     * @param ctx the test context, or {@code null}.
     * @param tr the result of the test method, or {@code null}.
     */
    public MethodParameters(
        Map<String, String> params,
        Map<String, String> methodParams,
        Object @Nullable [] pv,
        @Nullable Method m,
        @Nullable ITestContext ctx,
        @Nullable ITestResult tr) {
      Map<String, String> allParams = new HashMap<>();
      allParams.putAll(params);
      allParams.putAll(methodParams);
      xmlParameters = allParams;
      currentTestMethod = m;
      context = ctx;
      parameterValues = pv;
      testResult = tr;
    }
  }

  private static final class ImmutableDataProvidable implements IDataProvidable {
    private final String dataProvider;
    private final @Nullable Class<?> dataProviderClass;
    private final String dataProviderDynamicClass;

    private ImmutableDataProvidable(
        String dataProvider,
        @Nullable Class<?> dataProviderClass,
        String dataProviderDynamicClass) {
      this.dataProvider = dataProvider;
      this.dataProviderClass = dataProviderClass;
      this.dataProviderDynamicClass =
          dataProviderDynamicClass != null ? dataProviderDynamicClass : "";
    }

    @Override
    public String getDataProvider() {
      return dataProvider;
    }

    @Override
    public void setDataProvider(String v) {}

    @Override
    public @Nullable Class<?> getDataProviderClass() {
      return dataProviderClass;
    }

    @Override
    public void setDataProviderClass(@Nullable Class<?> v) {}

    @Override
    public String getDataProviderDynamicClass() {
      return dataProviderDynamicClass;
    }

    @Override
    public void setDataProviderDynamicClass(String v) {}
  }
}
