package org.testng.internal.annotations;

import java.lang.annotation.Annotation;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;
import org.testng.ITestNGMethod;
import org.testng.ITestObjectFactory;
import org.testng.annotations.IAnnotation;
import org.testng.annotations.IConfigurationAnnotation;
import org.testng.annotations.IDataProviderAnnotation;
import org.testng.annotations.IFactoryAnnotation;
import org.testng.annotations.IParametersAnnotation;
import org.testng.annotations.ITestAnnotation;
import org.testng.internal.ConstructorOrMethod;
import org.testng.internal.TestNGMethod;
import org.testng.internal.Utils;
import org.testng.internal.reflect.ReflectionHelper;
import org.testng.log4testng.Logger;
import org.testng.xml.XmlTest;

/**
 * Static helpers that find TestNG annotations through an {@link IAnnotationFinder}. Each helper
 * returns the type of the annotation, so the callers need no cast. The class also merges the
 * configuration annotations of a method into one, and finds the test methods of a class.
 */
public class AnnotationHelper {
  private static final Logger LOGGER = Logger.getLogger(AnnotationHelper.class);
  private static final String SUFFIX =
      "Please check if all classes being referred to, in the annotation are available in the classpath.";

  private static final List<Class<? extends IAnnotation>> ALL_ANNOTATIONS =
      Arrays.asList(
          ITestAnnotation.class,
          IBeforeClass.class,
          IAfterClass.class,
          IBeforeMethod.class,
          IAfterMethod.class,
          IDataProviderAnnotation.class,
          IFactoryAnnotation.class,
          IParametersAnnotation.class,
          IBeforeSuite.class,
          IAfterSuite.class,
          IBeforeTest.class,
          IAfterTest.class,
          IBeforeGroups.class,
          IAfterGroups.class);

  private static final List<Class<? extends IAnnotation>> CONFIGURATION_CLASSES =
      Arrays.asList(
          IBeforeSuite.class, IAfterSuite.class,
          IBeforeTest.class, IAfterTest.class,
          IBeforeGroups.class, IAfterGroups.class,
          IBeforeClass.class, IAfterClass.class,
          IBeforeMethod.class, IAfterMethod.class);

  private AnnotationHelper() {
    // Only static methods. Do not create an instance.
  }

  /**
   * Returns the {@code @Test} of a class. The default finder also looks at the superclasses, and
   * returns the first one that it finds.
   *
   * @param finder finds the annotation.
   * @param cls the class.
   * @return the annotation, or {@code null} when there is none.
   */
  public static @Nullable ITestAnnotation findTest(IAnnotationFinder finder, Class<?> cls) {
    return finder.findAnnotation(cls, ITestAnnotation.class);
  }

  /**
   * Returns the {@code @Test} of a method. The default finder does not look at the class.
   *
   * @param finder finds the annotation.
   * @param m the method.
   * @return the annotation, or {@code null} when the method has none.
   */
  public static @Nullable ITestAnnotation findTest(IAnnotationFinder finder, Method m) {
    return finder.findAnnotation(m, ITestAnnotation.class);
  }

  /**
   * Returns the {@code @Test} of a test method. When the method has none, the default finder looks
   * at the class that runs the method.
   *
   * @param finder finds the annotation.
   * @param m the test method.
   * @return the annotation, or {@code null} when there is none.
   */
  public static @Nullable ITestAnnotation findTest(IAnnotationFinder finder, ITestNGMethod m) {
    return finder.findAnnotation(m, ITestAnnotation.class);
  }

  /**
   * Returns the {@code @Factory} of a method.
   *
   * @param finder finds the annotation.
   * @param m the method.
   * @return the annotation, or {@code null} when the method has none.
   */
  public static @Nullable IFactoryAnnotation findFactory(IAnnotationFinder finder, Method m) {
    return finder.findAnnotation(m, IFactoryAnnotation.class);
  }

  /**
   * Returns the {@code @Factory} of a constructor.
   *
   * @param finder finds the annotation.
   * @param c the constructor.
   * @return the annotation, or {@code null} when the constructor has none.
   */
  public static @Nullable IFactoryAnnotation findFactory(
      IAnnotationFinder finder, Constructor<?> c) {
    return finder.findAnnotation(c, IFactoryAnnotation.class);
  }

  /**
   * Merges the configuration annotations of a method into one annotation.
   *
   * <p>A method can have more than one, for example {@code @BeforeSuite} and {@code @BeforeTest}.
   * The result marks each kind that the method has. The shared settings, such as the groups and
   * {@code alwaysRun}, come from the last annotation in this order:
   *
   * <ol>
   *   <li>{@code @BeforeSuite}, then {@code @AfterSuite}
   *   <li>{@code @BeforeTest}, then {@code @AfterTest}
   *   <li>{@code @BeforeGroups}, then {@code @AfterGroups}
   *   <li>{@code @BeforeClass}, then {@code @AfterClass}
   *   <li>{@code @BeforeMethod}, then {@code @AfterMethod}
   * </ol>
   *
   * <p>{@code ignoreFailure} comes from the last of {@code @BeforeTest}, {@code @BeforeClass} and
   * {@code @BeforeMethod}.
   *
   * @param finder finds the annotations.
   * @param m the method or constructor.
   * @return The configuration annotation carried by the method, or {@code null} when it carries
   *     none.
   */
  public static @Nullable IConfigurationAnnotation findConfiguration(
      IAnnotationFinder finder, ConstructorOrMethod m) {
    IConfigurationAnnotation result = null;
    boolean ignoreFailure = false;
    IConfigurationAnnotation bs =
        (IConfigurationAnnotation) finder.findAnnotation(m, IBeforeSuite.class);
    IConfigurationAnnotation as =
        (IConfigurationAnnotation) finder.findAnnotation(m, IAfterSuite.class);
    IConfigurationAnnotation bt =
        (IConfigurationAnnotation) finder.findAnnotation(m, IBeforeTest.class);
    if (bt != null) {
      ignoreFailure = bt.isIgnoreFailure();
    }
    IConfigurationAnnotation at =
        (IConfigurationAnnotation) finder.findAnnotation(m, IAfterTest.class);
    IConfigurationAnnotation bg =
        (IConfigurationAnnotation) finder.findAnnotation(m, IBeforeGroups.class);
    IConfigurationAnnotation ag =
        (IConfigurationAnnotation) finder.findAnnotation(m, IAfterGroups.class);
    IConfigurationAnnotation bc =
        (IConfigurationAnnotation) finder.findAnnotation(m, IBeforeClass.class);
    if (bc != null) {
      ignoreFailure = bc.isIgnoreFailure();
    }
    IConfigurationAnnotation ac =
        (IConfigurationAnnotation) finder.findAnnotation(m, IAfterClass.class);
    IConfigurationAnnotation bm =
        (IConfigurationAnnotation) finder.findAnnotation(m, IBeforeMethod.class);
    if (bm != null) {
      ignoreFailure = bm.isIgnoreFailure();
    }
    IConfigurationAnnotation am =
        (IConfigurationAnnotation) finder.findAnnotation(m, IAfterMethod.class);

    if (bs != null
        || as != null
        || bt != null
        || at != null
        || bg != null
        || ag != null
        || bc != null
        || ac != null
        || bm != null
        || am != null) {
      result = createConfiguration(bs, as, bt, at, bg, ag, bc, ac, bm, am);
    }

    if (result instanceof ConfigurationAnnotation) {
      ((ConfigurationAnnotation) result).setIgnoreFailure(ignoreFailure);
    }

    return result;
  }

  /**
   * Merges the configuration annotations of a method into one annotation. See {@link
   * #findConfiguration(IAnnotationFinder, ConstructorOrMethod)}.
   *
   * @param finder finds the annotations.
   * @param m the method.
   * @return the merged annotation, or {@code null} when the method has no configuration annotation.
   */
  public static @Nullable IConfigurationAnnotation findConfiguration(
      IAnnotationFinder finder, Method m) {
    return findConfiguration(finder, new ConstructorOrMethod(m));
  }

  private static IConfigurationAnnotation createConfiguration(
      @Nullable IConfigurationAnnotation bs,
      @Nullable IConfigurationAnnotation as,
      @Nullable IConfigurationAnnotation bt,
      @Nullable IConfigurationAnnotation at,
      @Nullable IConfigurationAnnotation bg,
      @Nullable IConfigurationAnnotation ag,
      @Nullable IConfigurationAnnotation bc,
      @Nullable IConfigurationAnnotation ac,
      @Nullable IConfigurationAnnotation bm,
      @Nullable IConfigurationAnnotation am) {
    ConfigurationAnnotation result = new ConfigurationAnnotation();

    if (bs != null) {
      result.setBeforeSuite(true);
      finishInitialize(result, bs);
    }
    if (as != null) {
      result.setAfterSuite(true);
      finishInitialize(result, as);
    }
    if (bt != null) {
      result.setBeforeTest(true);
      finishInitialize(result, bt);
    }
    if (at != null) {
      result.setAfterTest(true);
      finishInitialize(result, at);
    }
    if (bg != null) {
      result.setBeforeGroups(bg.getBeforeGroups());
      finishInitialize(result, bg);
    }
    if (ag != null) {
      result.setAfterGroups(ag.getAfterGroups());
      finishInitialize(result, ag);
    }
    if (bc != null) {
      result.setBeforeTestClass(true);
      finishInitialize(result, bc);
    }
    if (ac != null) {
      result.setAfterTestClass(true);
      finishInitialize(result, ac);
    }
    if (bm != null) {
      result.setBeforeTestMethod(true);
      finishInitialize(result, bm);
    }
    if (am != null) {
      result.setAfterTestMethod(true);
      finishInitialize(result, am);
    }

    return result;
  }

  private static void finishInitialize(
      ConfigurationAnnotation result, IConfigurationAnnotation bs) {
    result.setIsBeforeGroups(bs.isBeforeGroups());
    result.setIsAfterGroups(bs.isAfterGroups());
    result.setFakeConfiguration(true);
    result.setAlwaysRun(bs.getAlwaysRun());
    result.setDependsOnGroups(bs.getDependsOnGroups());
    result.setDependsOnMethods(bs.getDependsOnMethods());
    result.setDescription(bs.getDescription());
    result.setEnabled(bs.getEnabled());
    result.setGroups(bs.getGroups());
    result.setInheritGroups(bs.getInheritGroups());
    result.setTimeOut(bs.getTimeOut());
    result.setPriority(bs.getPriority());
  }

  /**
   * Returns the TestNG annotation types. A class that has one of them, or has a method or
   * constructor with one of them, is a test class.
   *
   * @return the list. It is shared, so do not change it.
   */
  public static List<Class<? extends IAnnotation>> getAllAnnotations() {
    return ALL_ANNOTATIONS;
  }

  /**
   * Finds the test methods of a class and its superclasses, and creates a {@link TestNGMethod} for
   * each one.
   *
   * <p>A method is a test method when it has the annotation. It is also one when it is public and
   * not synthetic, its class has the annotation, and it has no {@code @Factory}, {@code @Test} or
   * configuration annotation. The search skips these methods:
   *
   * <ul>
   *   <li>A method with a configuration annotation, when its class has {@code @Test}. It stays a
   *       configuration method only.
   *   <li>A method that returns a value, unless the suite allows return values.
   *   <li>A method with the Groovy annotation {@code groovy.transform.Internal}.
   * </ul>
   *
   * <p>A subclass method that the search collects hides the superclass method with the same name
   * and parameter types. A subclass method that the search does not collect hides nothing. Then the
   * search can collect the superclass method, and the test runs the subclass method. The result is
   * in no set order. The methods have no test instance yet.
   *
   * @param objectFactory goes to each method that this method creates.
   * @param rootClass the class to search first.
   * @param annotationClass the annotation that marks a test method.
   * @param annotationFinder finds the annotations.
   * @param xmlTest the {@code <test>} that runs the methods.
   * @return the test methods.
   */
  public static ITestNGMethod[] findMethodsWithAnnotation(
      ITestObjectFactory objectFactory,
      Class<?> rootClass,
      Class<? extends IAnnotation> annotationClass,
      IAnnotationFinder annotationFinder,
      XmlTest xmlTest) {
    // Keep the methods by name and parameter types. Then a subclass method that the search collects
    // hides the same method of a superclass. A subclass method that it does not collect hides
    // nothing.
    Map<String, ITestNGMethod> vResult = new HashMap<>();

    try {
      vResult = new HashMap<>();
      Class<?> cls = rootClass;

      Predicate<Class<?>> condition =
          c -> {
            if (c == null) {
              return false;
            }
            return !Object.class.equals(c);
          };
      while (condition.test(cls)) {
        boolean hasClassAnnotation = isAnnotationPresent(annotationFinder, cls, annotationClass);
        Method[] methods = ReflectionHelper.getLocalMethods(cls);
        for (Method m : methods) {
          boolean hasMethodAnnotation = isAnnotationPresent(annotationFinder, m, annotationClass);
          boolean hasTestNGAnnotation =
              isAnnotationPresent(annotationFinder, m, IFactoryAnnotation.class)
                  || isAnnotationPresent(annotationFinder, m, ITestAnnotation.class)
                  || isAnnotationPresent(annotationFinder, m);
          boolean isPublic = Modifier.isPublic(m.getModifiers());
          boolean isSynthetic = m.isSynthetic();
          if ((isPublic && hasClassAnnotation && !isSynthetic && !hasTestNGAnnotation)
              || hasMethodAnnotation) {

            // A class-level @Test does not make a configuration method a test method too.
            if (isAnnotationPresent(annotationFinder, m, IConfigurationAnnotation.class)
                && isAnnotationPresent(annotationFinder, cls, ITestAnnotation.class)) {
              Utils.log(
                  "",
                  3,
                  "Method "
                      + m
                      + " has a configuration annotation"
                      + " and a class-level @Test. This method will only be kept as a"
                      + " configuration method.");

              continue;
            }

            // Skip a method that returns a value, unless the suite allows return values.
            if (m.getReturnType() != void.class && !xmlTest.getAllowReturnValues()) {
              Utils.log(
                  "",
                  2,
                  "Method "
                      + m
                      + " has a @Test annotation"
                      + " but also a return value:"
                      + " ignoring it. Use <suite allow-return-values=\"true\"> to fix this");
              continue;
            }

            if (Arrays.stream(m.getAnnotations())
                .anyMatch(a -> "groovy.transform.Internal".equals(a.annotationType().getName()))) {
              Utils.log(
                  "", 2, "Method " + m + " is being skipped since it a Groovy internal method.");
              continue;
            }

            String key = createMethodKey(m);
            vResult.computeIfAbsent(
                key, k -> new TestNGMethod(objectFactory, m, annotationFinder, xmlTest, null));
          }
        } // for
        // Then search the superclass.
        cls = cls.getSuperclass();
      } // while

    } catch (SecurityException e) {
      LOGGER.error(e.getMessage(), e);
    }
    return vResult.values().toArray(new ITestNGMethod[0]);
  }

  /**
   * Returns a Java annotation of a class, or of its nearest superclass that has it. It reads the
   * annotation directly, so no annotation transformer runs.
   *
   * @param annotationClass the Java annotation type.
   * @param parameterClass the class to search first.
   * @return the annotation, or {@code null} when no class has it.
   */
  public static <A extends Annotation> @Nullable A findAnnotationSuperClasses(
      Class<A> annotationClass, Class<?> parameterClass) {
    Class<?> c = parameterClass;
    while (c != null) {
      A result = c.getAnnotation(annotationClass);
      if (result != null) {
        return result;
      } else {
        c = c.getSuperclass();
      }
    }
    return null;
  }

  private static boolean isAnnotationPresent(IAnnotationFinder annotationFinder, Method m) {
    for (Class<? extends IAnnotation> a : AnnotationHelper.CONFIGURATION_CLASSES) {
      if (annotationFinder.findAnnotation(m, a) != null) {
        return true;
      }
    }

    return false;
  }

  private static boolean isAnnotationPresent(
      IAnnotationFinder annotationFinder, Method m, Class<? extends IAnnotation> annotationClass) {
    if (!annotationClass.equals(IConfigurationAnnotation.class)) {
      return annotationFinder.findAnnotation(m, annotationClass) != null;
    }
    boolean found = false;
    for (Class<? extends IAnnotation> clazz : CONFIGURATION_CLASSES) {
      if (annotationFinder.findAnnotation(m, clazz) != null) {
        found = true;
        break;
      }
    }
    return found;
  }

  private static boolean isAnnotationPresent(
      IAnnotationFinder annotationFinder,
      Class<?> cls,
      Class<? extends IAnnotation> annotationClass) {
    return annotationFinder.findAnnotation(cls, annotationClass) != null;
  }

  /**
   * Returns a key made of the name of the method and its parameter types, without its class.
   *
   * @return the key.
   */
  private static String createMethodKey(Method m) {
    StringBuilder result = new StringBuilder(m.getName());
    for (Class<?> paramClass : m.getParameterTypes()) {
      result.append(' ').append(paramClass.toString());
    }

    return result.toString();
  }

  static <A extends Annotation> A getAnnotationFromClass(Class<?> clazz, Class<A> a) {
    Objects.requireNonNull(clazz, "Cannot retrieve annotations from a null class.");
    Objects.requireNonNull(a, "Cannot work with a null annotation");
    try {
      return clazz.getAnnotation(a);
    } catch (Throwable t) {
      String msg =
          "Encountered problems when parsing the annotation on class "
              + clazz.getCanonicalName()
              + ". ";
      msg += SUFFIX;
      throw new TypeNotPresentException(msg, t);
    }
  }

  static <A extends Annotation> A getAnnotationFromMethod(Method method, Class<A> a) {
    Objects.requireNonNull(method, "Cannot retrieve annotations from a null method.");
    Objects.requireNonNull(a, "Cannot work with a null annotation");
    try {
      return method.getAnnotation(a);
    } catch (Throwable t) {
      String mname = method.getDeclaringClass().getCanonicalName() + "." + method.getName();
      String msg = "Encountered problems when parsing the annotation on method " + mname + "(). ";
      msg += SUFFIX;
      throw new TypeNotPresentException(msg, t);
    }
  }

  static <A extends Annotation> A getAnnotationFromConstructor(Constructor<?> c, Class<A> a) {
    Objects.requireNonNull(c, "Cannot retrieve annotations from a null constructor.");
    Objects.requireNonNull(a, "Cannot work with a null annotation");
    try {
      return c.getAnnotation(a);
    } catch (Throwable t) {
      String msg =
          "Encountered problems when parsing the annotation on constructor " + c.getName() + ". ";
      msg += SUFFIX;
      throw new TypeNotPresentException(msg, t);
    }
  }
}
