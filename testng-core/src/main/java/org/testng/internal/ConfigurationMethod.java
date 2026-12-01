package org.testng.internal;

import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.testng.ITestNGMethod;
import org.testng.ITestObjectFactory;
import org.testng.annotations.IAnnotation;
import org.testng.annotations.IConfigurationAnnotation;
import org.testng.annotations.ITestAnnotation;
import org.testng.internal.annotations.AnnotationHelper;
import org.testng.internal.annotations.ConfigurationAnnotation;
import org.testng.internal.annotations.IAfterClass;
import org.testng.internal.annotations.IAfterGroups;
import org.testng.internal.annotations.IAfterMethod;
import org.testng.internal.annotations.IAfterSuite;
import org.testng.internal.annotations.IAfterTest;
import org.testng.internal.annotations.IAnnotationFinder;
import org.testng.internal.annotations.IBaseBeforeAfterMethod;
import org.testng.internal.annotations.IBeforeClass;
import org.testng.internal.annotations.IBeforeGroups;
import org.testng.internal.annotations.IBeforeMethod;
import org.testng.internal.annotations.IBeforeSuite;
import org.testng.internal.annotations.IBeforeTest;
import org.testng.log4testng.Logger;
import org.testng.xml.XmlTest;

/**
 * A configuration method, such as a {@code @BeforeClass} or an {@code @AfterGroups} method.
 *
 * <p>The constructor reads the annotation of the method. It takes values such as the groups, the
 * dependencies and the time-out from it. The static {@code create...} methods make the
 * configuration methods of one kind for a test class.
 */
public class ConfigurationMethod extends BaseTestMethod {

  private final boolean m_isBeforeSuiteConfiguration;
  private final boolean m_isAfterSuiteConfiguration;

  private final boolean m_isBeforeTestConfiguration;
  private final boolean m_isAfterTestConfiguration;

  private final boolean m_isBeforeClassConfiguration;
  private final boolean m_isAfterClassConfiguration;

  private final boolean m_isBeforeMethodConfiguration;
  private final boolean m_isAfterMethodConfiguration;

  private boolean m_isBeforeGroupsConfiguration;
  private boolean m_isAfterGroupsConfiguration;

  private final boolean m_isIgnoreFailure;
  private boolean m_inheritGroupsFromTestClass = false;

  private ConfigurationMethod(
      ITestObjectFactory objectFactory,
      ConstructorOrMethod com,
      IAnnotationFinder annotationFinder,
      boolean isBeforeSuite,
      boolean isAfterSuite,
      boolean isBeforeTest,
      boolean isAfterTest,
      boolean isBeforeClass,
      boolean isAfterClass,
      boolean isBeforeMethod,
      boolean isAfterMethod,
      boolean isIgnoreFailure,
      String[] beforeGroups,
      String[] afterGroups,
      boolean initialize,
      IObject.@Nullable IdentifiableObject instance) {
    super(objectFactory, com.getName(), com, annotationFinder, instance);
    if (initialize) {
      init();
    }

    m_isBeforeSuiteConfiguration = isBeforeSuite;
    m_isAfterSuiteConfiguration = isAfterSuite;

    m_isBeforeTestConfiguration = isBeforeTest;
    m_isAfterTestConfiguration = isAfterTest;

    m_isBeforeClassConfiguration = isBeforeClass;
    m_isAfterClassConfiguration = isAfterClass;

    m_isBeforeMethodConfiguration = isBeforeMethod;
    m_isAfterMethodConfiguration = isAfterMethod;

    m_isIgnoreFailure = isIgnoreFailure;

    m_beforeGroups = beforeGroups;
    m_afterGroups = afterGroups;
  }

  /**
   * Creates a configuration method, and reads its annotation.
   *
   * @param objectFactory the factory that creates the objects that this method needs.
   * @param com the Java method.
   * @param annotationFinder the finder that reads the annotations.
   * @param isBeforeSuite whether it is a {@code @BeforeSuite} method.
   * @param isAfterSuite whether it is an {@code @AfterSuite} method.
   * @param isBeforeTest whether it is a {@code @BeforeTest} method.
   * @param isAfterTest whether it is an {@code @AfterTest} method.
   * @param isBeforeClass whether it is a {@code @BeforeClass} method.
   * @param isAfterClass whether it is an {@code @AfterClass} method.
   * @param isBeforeMethod whether it is a {@code @BeforeMethod} method.
   * @param isAfterMethod whether it is an {@code @AfterMethod} method.
   * @param isIgnoreFailure whether TestNG ignores a failure of this method. For this method, it
   *     replaces the {@code configfailurepolicy} of the suite.
   * @param beforeGroups the groups that a {@code @BeforeGroups} method runs before, or empty.
   * @param afterGroups the groups that an {@code @AfterGroups} method runs after, or empty.
   * @param xmlTest the {@code <test>} of the method, or {@code null}.
   * @param instance the test instance, or {@code null} when the method has none.
   */
  public ConfigurationMethod(
      ITestObjectFactory objectFactory,
      ConstructorOrMethod com,
      IAnnotationFinder annotationFinder,
      boolean isBeforeSuite,
      boolean isAfterSuite,
      boolean isBeforeTest,
      boolean isAfterTest,
      boolean isBeforeClass,
      boolean isAfterClass,
      boolean isBeforeMethod,
      boolean isAfterMethod,
      boolean isIgnoreFailure,
      String[] beforeGroups,
      String[] afterGroups,
      @Nullable XmlTest xmlTest,
      IObject.@Nullable IdentifiableObject instance) {
    this(
        objectFactory,
        com,
        annotationFinder,
        isBeforeSuite,
        isAfterSuite,
        isBeforeTest,
        isAfterTest,
        isBeforeClass,
        isAfterClass,
        isBeforeMethod,
        isAfterMethod,
        isIgnoreFailure,
        beforeGroups,
        afterGroups,
        true,
        instance);
    setXmlTest(xmlTest);
  }

  private static List<ITestNGMethod> createMethods(
      ITestObjectFactory objectFactory,
      ITestNGMethod[] methods,
      IAnnotationFinder finder,
      boolean isBeforeSuite,
      boolean isAfterSuite,
      boolean isBeforeTest,
      boolean isAfterTest,
      boolean isBeforeClass,
      boolean isAfterClass,
      boolean isBeforeMethod,
      boolean isAfterMethod,
      @Nullable XmlTest xmlTest,
      IObject.@Nullable IdentifiableObject instance) {
    List<ITestNGMethod> result = new ArrayList<>();
    for (ITestNGMethod method : methods) {
      if (Modifier.isStatic(method.getConstructorOrMethod().requireMethod().getModifiers())) {
        String msg =
            "Detected a static method ["
                + method.getQualifiedName()
                + "()]. Static configuration methods can cause "
                + "unexpected behavior.";
        Logger.getLogger(Configuration.class).warn(msg);
      }

      result.add(
          new ConfigurationMethod(
              objectFactory,
              method.getConstructorOrMethod(),
              finder,
              isBeforeSuite,
              isAfterSuite,
              isBeforeTest,
              isAfterTest,
              isBeforeClass,
              isAfterClass,
              isBeforeMethod,
              isAfterMethod,
              method.isIgnoreFailure(),
              EMPTY_STRING_ARRAY,
              EMPTY_STRING_ARRAY,
              xmlTest,
              instance));
    }

    return result;
  }

  /**
   * Creates the {@code @BeforeSuite} or the {@code @AfterSuite} methods.
   *
   * @param objectFactory the factory that creates the objects that the new methods need.
   * @param methods the methods that the method finder found.
   * @param annotationFinder the finder that reads the annotations.
   * @param isBefore {@code true} for {@code @BeforeSuite}, {@code false} for {@code @AfterSuite}.
   * @param instance the test instance, or {@code null}.
   * @return the new methods.
   */
  public static List<ITestNGMethod> createSuiteConfigurationMethods(
      ITestObjectFactory objectFactory,
      ITestNGMethod[] methods,
      IAnnotationFinder annotationFinder,
      boolean isBefore,
      IObject.@Nullable IdentifiableObject instance) {

    return createMethods(
        objectFactory,
        methods,
        annotationFinder,
        isBefore,
        !isBefore,
        false,
        false,
        false,
        false,
        false,
        false,
        null,
        instance);
  }

  /**
   * Creates the {@code @BeforeTest} or the {@code @AfterTest} methods.
   *
   * @param objectFactory the factory that creates the objects that the new methods need.
   * @param methods the methods that the method finder found.
   * @param annotationFinder the finder that reads the annotations.
   * @param isBefore {@code true} for {@code @BeforeTest}, {@code false} for {@code @AfterTest}.
   * @param xmlTest the {@code <test>} of the methods.
   * @param instance the test instance, or {@code null}.
   * @return the new methods.
   */
  public static List<ITestNGMethod> createTestConfigurationMethods(
      ITestObjectFactory objectFactory,
      ITestNGMethod[] methods,
      IAnnotationFinder annotationFinder,
      boolean isBefore,
      @Nullable XmlTest xmlTest,
      IObject.@Nullable IdentifiableObject instance) {
    return createMethods(
        objectFactory,
        methods,
        annotationFinder,
        false,
        false,
        isBefore,
        !isBefore,
        false,
        false,
        false,
        false,
        xmlTest,
        instance);
  }

  /**
   * Creates the {@code @BeforeClass} or the {@code @AfterClass} methods.
   *
   * @param objectFactory the factory that creates the objects that the new methods need.
   * @param methods the methods that the method finder found.
   * @param annotationFinder the finder that reads the annotations.
   * @param isBefore {@code true} for {@code @BeforeClass}, {@code false} for {@code @AfterClass}.
   * @param xmlTest the {@code <test>} of the methods.
   * @param instance the test instance, or {@code null}.
   * @return the new methods.
   */
  public static List<ITestNGMethod> createClassConfigurationMethods(
      ITestObjectFactory objectFactory,
      ITestNGMethod[] methods,
      IAnnotationFinder annotationFinder,
      boolean isBefore,
      @Nullable XmlTest xmlTest,
      IObject.@Nullable IdentifiableObject instance) {
    return createMethods(
        objectFactory,
        methods,
        annotationFinder,
        false,
        false,
        false,
        false,
        isBefore,
        !isBefore,
        false,
        false,
        xmlTest,
        instance);
  }

  /**
   * Creates the {@code @BeforeGroups} methods.
   *
   * @param objectFactory the factory that creates the objects that the new methods need.
   * @param methods the methods that the method finder found.
   * @param annotationFinder the finder that reads the annotations.
   * @param isBefore {@code true} to give each method the groups that it runs before. With {@code
   *     false}, the methods get no groups to run before.
   * @param instance the test instance, or {@code null}.
   * @return the new methods.
   */
  public static ITestNGMethod[] createBeforeConfigurationMethods(
      ITestObjectFactory objectFactory,
      ITestNGMethod[] methods,
      IAnnotationFinder annotationFinder,
      boolean isBefore,
      IObject.@Nullable IdentifiableObject instance) {
    ITestNGMethod[] result = new ITestNGMethod[methods.length];
    for (int i = 0; i < methods.length; i++) {
      result[i] =
          new ConfigurationMethod(
              objectFactory,
              methods[i].getConstructorOrMethod(),
              annotationFinder,
              false,
              false,
              false,
              false,
              false,
              false,
              false,
              false,
              false,
              isBefore ? methods[i].getBeforeGroups() : EMPTY_STRING_ARRAY,
              EMPTY_STRING_ARRAY,
              null,
              instance);
    }

    return result;
  }

  /**
   * Creates the {@code @AfterGroups} methods.
   *
   * @param objectFactory the factory that creates the objects that the new methods need.
   * @param methods the methods that the method finder found.
   * @param annotationFinder the finder that reads the annotations.
   * @param isBefore {@code false} to give each method the groups that it runs after. With {@code
   *     true}, each method gets the groups from its {@code @BeforeGroups} value instead.
   * @param instance the test instance, or {@code null}.
   * @return the new methods.
   */
  public static List<ITestNGMethod> createAfterConfigurationMethods(
      ITestObjectFactory objectFactory,
      ITestNGMethod[] methods,
      IAnnotationFinder annotationFinder,
      boolean isBefore,
      IObject.@Nullable IdentifiableObject instance) {
    return Arrays.stream(methods)
        .parallel()
        .map(
            m ->
                new ConfigurationMethod(
                    objectFactory,
                    m.getConstructorOrMethod(),
                    annotationFinder,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    false,
                    EMPTY_STRING_ARRAY,
                    isBefore ? m.getBeforeGroups() : m.getAfterGroups(),
                    null,
                    instance))
        .collect(Collectors.toList());
  }

  /**
   * Creates the {@code @BeforeMethod} or the {@code @AfterMethod} methods.
   *
   * @param objectFactory the factory that creates the objects that the new methods need.
   * @param methods the methods that the method finder found.
   * @param annotationFinder the finder that reads the annotations.
   * @param isBefore {@code true} for {@code @BeforeMethod}, {@code false} for {@code @AfterMethod}.
   * @param xmlTest the {@code <test>} of the methods.
   * @param instance the test instance, or {@code null}.
   * @return the new methods.
   */
  public static List<ITestNGMethod> createTestMethodConfigurationMethods(
      ITestObjectFactory objectFactory,
      ITestNGMethod[] methods,
      IAnnotationFinder annotationFinder,
      boolean isBefore,
      @Nullable XmlTest xmlTest,
      IObject.@Nullable IdentifiableObject instance) {
    return createMethods(
        objectFactory,
        methods,
        annotationFinder,
        false,
        false,
        false,
        false,
        false,
        false,
        isBefore,
        !isBefore,
        xmlTest,
        instance);
  }

  /** Tells if this is an {@code @AfterClass} method. */
  @Override
  public boolean isAfterClassConfiguration() {
    return m_isAfterClassConfiguration;
  }
  /** Tells if this is an {@code @AfterMethod} method. */
  @Override
  public boolean isAfterMethodConfiguration() {
    return m_isAfterMethodConfiguration;
  }
  /** Tells if this is a {@code @BeforeClass} method. */
  @Override
  public boolean isBeforeClassConfiguration() {
    return m_isBeforeClassConfiguration;
  }
  /** Tells if this is a {@code @BeforeMethod} method. */
  @Override
  public boolean isBeforeMethodConfiguration() {
    return m_isBeforeMethodConfiguration;
  }

  /** Tells if this is an {@code @AfterSuite} method. */
  @Override
  public boolean isAfterSuiteConfiguration() {
    return m_isAfterSuiteConfiguration;
  }

  /** Tells if this is a {@code @BeforeSuite} method. */
  @Override
  public boolean isBeforeSuiteConfiguration() {
    return m_isBeforeSuiteConfiguration;
  }

  @Override
  public boolean isBeforeTestConfiguration() {
    return m_isBeforeTestConfiguration;
  }

  @Override
  public boolean isAfterTestConfiguration() {
    return m_isAfterTestConfiguration;
  }

  @Override
  public boolean isBeforeGroupsConfiguration() {
    return m_beforeGroups != null && m_beforeGroups.length > 0;
  }

  @Override
  public boolean hasBeforeGroupsConfiguration() {
    return this.m_isBeforeGroupsConfiguration;
  }

  @Override
  public boolean hasAfterGroupsConfiguration() {
    return this.m_isAfterGroupsConfiguration;
  }

  @Override
  public boolean isAfterGroupsConfiguration() {
    return m_afterGroups != null && m_afterGroups.length > 0;
  }

  @Override
  public boolean isIgnoreFailure() {
    return this.m_isIgnoreFailure;
  }

  private boolean inheritGroupsFromTestClass() {
    return m_inheritGroupsFromTestClass;
  }

  private void init() {
    IConfigurationAnnotation annotation =
        AnnotationHelper.findConfiguration(m_annotationFinder, m_method.requireMethod());
    if (annotation != null) {
      m_inheritGroupsFromTestClass = annotation.getInheritGroups();
      setEnabled(annotation.getEnabled());
      setDescription(annotation.getDescription());
      setPriority(annotation.getPriority());
    }

    if (annotation != null && annotation.isFakeConfiguration()) {
      if (annotation.getBeforeSuite()) {
        initGroups(IBeforeSuite.class);
      }
      if (annotation.getAfterSuite()) {
        initGroups(IAfterSuite.class);
      }
      if (annotation.getBeforeTest()) {
        initGroups(IBeforeTest.class);
      }
      if (annotation.getAfterTest()) {
        initGroups(IAfterTest.class);
      }
      this.m_isBeforeGroupsConfiguration = annotation.isBeforeGroups();
      this.m_isAfterGroupsConfiguration = annotation.isAfterGroups();

      if (annotation.getBeforeGroups().length != 0) {
        initBeforeAfterGroups(IBeforeGroups.class, annotation.getBeforeGroups());
      }
      if (annotation.getAfterGroups().length != 0) {
        initBeforeAfterGroups(IAfterGroups.class, annotation.getAfterGroups());
      }
      if (annotation.getBeforeTestClass()) {
        initGroups(IBeforeClass.class);
      }
      if (annotation.getAfterTestClass()) {
        initGroups(IAfterClass.class);
      }
      if (annotation.getBeforeTestMethod()) {
        initGroups(IBeforeMethod.class);
      }
      if (annotation.getAfterTestMethod()) {
        initGroups(IAfterMethod.class);
      }
    } else {
      initGroups(IConfigurationAnnotation.class);
    }

    // When the annotation asks to inherit the groups, also add the groups of the @Test annotation
    // on the class.
    if (inheritGroupsFromTestClass()) {
      ITestAnnotation classAnnotation =
          m_annotationFinder.findAnnotation(m_methodClass, ITestAnnotation.class);
      if (classAnnotation != null) {
        String[] groups = classAnnotation.getGroups();
        Map<String, String> newGroups = new HashMap<>();
        for (String g : getGroups()) {
          newGroups.put(g, g);
        }
        if (groups != null) {
          for (String g : groups) {
            newGroups.put(g, g);
          }
          setGroups(newGroups.values().toArray(EMPTY_STRING_ARRAY));
        }
      }
    }

    if (annotation != null) {
      setTimeOut(annotation.getTimeOut());
    }
  }

  @Override
  public ConfigurationMethod clone() {
    ConfigurationMethod clone =
        new ConfigurationMethod(
            m_objectFactory,
            getConstructorOrMethod(),
            getAnnotationFinder(),
            isBeforeSuiteConfiguration(),
            isAfterSuiteConfiguration(),
            isBeforeTestConfiguration(),
            isAfterTestConfiguration(),
            isBeforeClassConfiguration(),
            isAfterClassConfiguration(),
            isBeforeMethodConfiguration(),
            isAfterMethodConfiguration(),
            isIgnoreFailure(),
            getBeforeGroups(),
            getAfterGroups(),
            false /* do not call init() */,
            cloneInstance());
    clone.m_testClass = getTestClass();
    clone.setDate(getDate());
    clone.setGroups(getGroups());
    clone.setGroupsDependedUpon(getGroupsDependedUpon(), Collections.emptyList());
    clone.setMethodsDependedUpon(getMethodsDependedUpon());
    clone.setAlwaysRun(isAlwaysRun());
    clone.setMissingGroup(getMissingGroup());
    clone.setDescription(getDescription());
    clone.setPriority(getPriority());
    clone.setEnabled(getEnabled());
    clone.setParameterInvocationCount(getParameterInvocationCount());
    clone.m_inheritGroupsFromTestClass = inheritGroupsFromTestClass();

    return clone;
  }

  /**
   * Tells if this {@code @BeforeMethod} method has {@code firstTimeOnly = true}. Such a method runs
   * only before the first invocation of a test method.
   *
   * @return {@code false} for any other kind of method.
   */
  public boolean isFirstTimeOnly() {
    boolean result = false;
    IAnnotation before =
        m_annotationFinder.findAnnotation(getConstructorOrMethod(), IBeforeMethod.class);
    if (before != null) {
      result = ((ConfigurationAnnotation) before).isFirstTimeOnly();
    }
    return result;
  }

  /**
   * Tells if this {@code @AfterMethod} method has {@code lastTimeOnly = true}. Such a method runs
   * only after the last invocation of a test method.
   *
   * @return {@code false} for any other kind of method.
   */
  public boolean isLastTimeOnly() {
    boolean result = false;
    IAnnotation before =
        m_annotationFinder.findAnnotation(getConstructorOrMethod(), IAfterMethod.class);
    if (before != null) {
      result = ((ConfigurationAnnotation) before).isLastTimeOnly();
    }
    return result;
  }

  /**
   * Returns the {@code onlyForGroups} value of a {@code @BeforeMethod} or {@code @AfterMethod}
   * method. Such a method runs only for the test methods of these groups.
   *
   * @return the groups, or an empty array for any other kind of method.
   */
  public String[] getGroupFilters() {
    IBaseBeforeAfterMethod beforeAfter;
    beforeAfter = m_annotationFinder.findAnnotation(getConstructorOrMethod(), IBeforeMethod.class);
    if (beforeAfter == null) {
      beforeAfter = m_annotationFinder.findAnnotation(getConstructorOrMethod(), IAfterMethod.class);
    }
    if (beforeAfter == null) {
      return EMPTY_STRING_ARRAY;
    }
    return beforeAfter.getGroupFilters();
  }
}
