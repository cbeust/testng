package org.testng.internal;

import static org.testng.internal.TestNGMethodFinder.MethodType.AFTER_CLASS;
import static org.testng.internal.TestNGMethodFinder.MethodType.AFTER_GROUPS;
import static org.testng.internal.TestNGMethodFinder.MethodType.AFTER_SUITE;
import static org.testng.internal.TestNGMethodFinder.MethodType.AFTER_TEST;
import static org.testng.internal.TestNGMethodFinder.MethodType.AFTER_TEST_METHOD;
import static org.testng.internal.TestNGMethodFinder.MethodType.BEFORE_CLASS;
import static org.testng.internal.TestNGMethodFinder.MethodType.BEFORE_GROUPS;
import static org.testng.internal.TestNGMethodFinder.MethodType.BEFORE_SUITE;
import static org.testng.internal.TestNGMethodFinder.MethodType.BEFORE_TEST;
import static org.testng.internal.TestNGMethodFinder.MethodType.BEFORE_TEST_METHOD;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import org.testng.ITestMethodFinder;
import org.testng.ITestNGMethod;
import org.testng.ITestObjectFactory;
import org.testng.annotations.IConfigurationAnnotation;
import org.testng.annotations.ITestAnnotation;
import org.testng.internal.annotations.AnnotationHelper;
import org.testng.internal.annotations.IAnnotationFinder;
import org.testng.xml.XmlTest;

/**
 * Finds the test methods and the configuration methods of a class by their annotations. This is the
 * finder that TestNG uses by default.
 */
public class TestNGMethodFinder implements ITestMethodFinder {
  enum MethodType {
    BEFORE_SUITE,
    AFTER_SUITE,
    BEFORE_TEST,
    AFTER_TEST,
    BEFORE_CLASS,
    AFTER_CLASS,
    BEFORE_TEST_METHOD,
    AFTER_TEST_METHOD,
    BEFORE_GROUPS,
    AFTER_GROUPS
  }

  private final ITestObjectFactory objectFactory;
  private final RunInfo runInfo;
  private final IAnnotationFinder annotationFinder;
  private final Comparator<ITestNGMethod> comparator;

  /**
   * Creates a finder that adds no order of its own to the configuration methods. The methods still
   * follow their dependencies, the class hierarchy and their priority. Methods that these rules do
   * not order have no set order.
   *
   * @param objectFactory goes to each method that the finder creates.
   * @param runInfo the method selectors that filter the configuration methods.
   * @param annotationFinder finds the annotations.
   */
  public TestNGMethodFinder(
      ITestObjectFactory objectFactory, RunInfo runInfo, IAnnotationFinder annotationFinder) {
    this(objectFactory, runInfo, annotationFinder, MethodSorting.NONE);
  }

  /**
   * Creates a finder that sorts the configuration methods. The methods follow their dependencies
   * and the class hierarchy. Within those rules, the finder sorts them by priority, and then with
   * the comparator.
   *
   * @param objectFactory goes to each method that the finder creates.
   * @param runInfo the method selectors that filter the configuration methods.
   * @param annotationFinder finds the annotations.
   * @param comparator sorts the configuration methods that have the same priority.
   */
  public TestNGMethodFinder(
      ITestObjectFactory objectFactory,
      RunInfo runInfo,
      IAnnotationFinder annotationFinder,
      Comparator<ITestNGMethod> comparator) {
    this.objectFactory = objectFactory;
    this.runInfo = runInfo;
    this.annotationFinder = annotationFinder;
    this.comparator = comparator;
  }

  @Override
  public ITestNGMethod[] getTestMethods(Class<?> clazz, XmlTest xmlTest) {
    return AnnotationHelper.findMethodsWithAnnotation(
        objectFactory, clazz, ITestAnnotation.class, annotationFinder, xmlTest);
  }

  @Override
  public ITestNGMethod[] getBeforeClassMethods(Class<?> cls) {
    return findConfiguration(cls, BEFORE_CLASS);
  }

  @Override
  public ITestNGMethod[] getAfterClassMethods(Class<?> cls) {
    return findConfiguration(cls, AFTER_CLASS);
  }

  @Override
  public ITestNGMethod[] getBeforeTestMethods(Class<?> cls) {
    return findConfiguration(cls, BEFORE_TEST_METHOD);
  }

  @Override
  public ITestNGMethod[] getAfterTestMethods(Class<?> cls) {
    return findConfiguration(cls, AFTER_TEST_METHOD);
  }

  @Override
  public ITestNGMethod[] getBeforeSuiteMethods(Class<?> cls) {
    return findConfiguration(cls, BEFORE_SUITE);
  }

  @Override
  public ITestNGMethod[] getAfterSuiteMethods(Class<?> cls) {
    return findConfiguration(cls, AFTER_SUITE);
  }

  @Override
  public ITestNGMethod[] getBeforeTestConfigurationMethods(Class<?> clazz) {
    return findConfiguration(clazz, BEFORE_TEST);
  }

  @Override
  public ITestNGMethod[] getAfterTestConfigurationMethods(Class<?> clazz) {
    return findConfiguration(clazz, AFTER_TEST);
  }

  @Override
  public ITestNGMethod[] getBeforeGroupsConfigurationMethods(Class<?> clazz) {
    return findConfiguration(clazz, BEFORE_GROUPS);
  }

  @Override
  public ITestNGMethod[] getAfterGroupsConfigurationMethods(Class<?> clazz) {
    return findConfiguration(clazz, AFTER_GROUPS);
  }

  private ITestNGMethod[] findConfiguration(
      final Class<?> clazz, final MethodType configurationType) {
    List<ITestNGMethod> vResult = new ArrayList<>();

    Set<Method> methods = ClassHelper.getAvailableMethodsExcludingDefaults(clazz);

    for (Method m : methods) {
      IConfigurationAnnotation configuration =
          AnnotationHelper.findConfiguration(annotationFinder, m);

      if (null == configuration) {
        continue;
      }

      boolean create;
      boolean isBeforeSuite = false;
      boolean isAfterSuite = false;
      boolean isBeforeTest = false;
      boolean isAfterTest = false;
      boolean isBeforeClass = false;
      boolean isAfterClass = false;
      boolean isBeforeTestMethod = false;
      boolean isAfterTestMethod = false;
      String[] beforeGroups = new String[0];
      String[] afterGroups = new String[0];

      switch (configurationType) {
        case BEFORE_SUITE:
          create = configuration.getBeforeSuite();
          isBeforeSuite = true;
          break;
        case AFTER_SUITE:
          create = configuration.getAfterSuite();
          isAfterSuite = true;
          break;
        case BEFORE_TEST:
          create = configuration.getBeforeTest();
          isBeforeTest = true;
          break;
        case AFTER_TEST:
          create = configuration.getAfterTest();
          isAfterTest = true;
          break;
        case BEFORE_CLASS:
          create = configuration.getBeforeTestClass();
          isBeforeClass = true;
          break;
        case AFTER_CLASS:
          create = configuration.getAfterTestClass();
          isAfterClass = true;
          break;
        case BEFORE_TEST_METHOD:
          create = configuration.getBeforeTestMethod();
          isBeforeTestMethod = true;
          break;
        case AFTER_TEST_METHOD:
          create = configuration.getAfterTestMethod();
          isAfterTestMethod = true;
          break;
        case BEFORE_GROUPS:
          beforeGroups = configuration.getBeforeGroups();
          create =
              shouldCreateBeforeAfterGroup(beforeGroups, annotationFinder, clazz, configuration);
          isBeforeTestMethod = true;
          break;
        case AFTER_GROUPS:
          afterGroups = configuration.getAfterGroups();
          create =
              shouldCreateBeforeAfterGroup(afterGroups, annotationFinder, clazz, configuration);
          isAfterTestMethod = true;
          break;
        default:
          throw new AssertionError("Unexpected value: " + configurationType);
      }

      if (create) {
        boolean ignoreFailure = configuration.isIgnoreFailure();
        addConfigurationMethod(
            clazz,
            vResult,
            m,
            isBeforeSuite,
            isAfterSuite,
            isBeforeTest,
            isAfterTest,
            isBeforeClass,
            isAfterClass,
            isBeforeTestMethod,
            isAfterTestMethod,
            ignoreFailure,
            beforeGroups,
            afterGroups);
      }
    }

    List<ITestNGMethod> excludedMethods = new ArrayList<>();
    boolean unique = configurationType == BEFORE_SUITE || configurationType == AFTER_SUITE;
    return MethodHelper.collectAndOrderMethods(
        new ArrayList<>(vResult),
        false /* forTests */,
        runInfo,
        annotationFinder,
        unique,
        excludedMethods,
        comparator);
  }

  private static boolean shouldCreateBeforeAfterGroup(
      String[] groups, IAnnotationFinder finder, Class<?> clazz, IConfigurationAnnotation config) {
    boolean isInheritGroups = config.getInheritGroups();
    boolean isBeforeAfterGroups = config.isBeforeGroups() || config.isAfterGroups();
    if (!isInheritGroups || !isBeforeAfterGroups) {
      return groups.length > 0;
    }
    // Only @BeforeGroups and @AfterGroups take the groups of the class-level @Test. The other
    // configuration annotations keep the old behavior.
    ITestAnnotation test = AnnotationHelper.findTest(finder, clazz);
    if (test == null) {
      return groups.length > 0;
    }
    return groups.length > 0 || test.getGroups().length > 0;
  }

  private void addConfigurationMethod(
      Class<?> clazz,
      List<ITestNGMethod> results,
      Method method,
      boolean isBeforeSuite,
      boolean isAfterSuite,
      boolean isBeforeTest,
      boolean isAfterTest,
      boolean isBeforeClass,
      boolean isAfterClass,
      boolean isBeforeTestMethod,
      boolean isAfterTestMethod,
      boolean isIgnoreFailure,
      String[] beforeGroups,
      String[] afterGroups) {
    if (method.getDeclaringClass().isAssignableFrom(clazz)) {
      ConfigurationMethod confMethod =
          new ConfigurationMethod(
              objectFactory,
              new ConstructorOrMethod(method),
              annotationFinder,
              isBeforeSuite,
              isAfterSuite,
              isBeforeTest,
              isAfterTest,
              isBeforeClass,
              isAfterClass,
              isBeforeTestMethod,
              isAfterTestMethod,
              isIgnoreFailure,
              beforeGroups,
              afterGroups,
              this.runInfo.getXmlTest(),
              null);
      results.add(confMethod);
    }
  }
}
