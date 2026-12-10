package org.testng.internal;

import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.testng.IMethodInstance;
import org.testng.ITestClass;
import org.testng.ITestNGMethod;
import org.testng.TestNGException;
import org.testng.annotations.IConfigurationAnnotation;
import org.testng.annotations.ITestAnnotation;
import org.testng.annotations.ITestOrConfiguration;
import org.testng.internal.annotations.AnnotationHelper;
import org.testng.internal.annotations.IAnnotationFinder;
import org.testng.internal.collections.Pair;
import org.testng.internal.invokers.IInvocationStatus;
import org.testng.util.TimeUtils;
import org.testng.xml.XmlTest;

/** Helps to select, sort and match the test methods and the configuration methods. */
public class MethodHelper {
  private static final Map<ITestNGMethod[], Graph<ITestNGMethod>> GRAPH_CACHE =
      new ConcurrentHashMap<>();
  private static final Map<Method, String> CANONICAL_NAME_CACHE = new ConcurrentHashMap<>();
  private static final Map<Pair<String, String>, Boolean> MATCH_CACHE = new ConcurrentHashMap<>();

  /**
   * Selects the methods by group, and sorts them so that each method comes after the methods that
   * it depends on.
   *
   * @param methods the methods.
   * @param forTests {@code true} for test methods, {@code false} for configuration methods.
   * @param runInfo the method selectors of the run.
   * @param finder the finder that reads the annotations.
   * @param unique {@code true} to keep only one method of each name in a class hierarchy.
   * @param outExcludedMethods receives the methods that are left out.
   * @param comparator the order of the methods that no dependency orders.
   * @return the methods, in order.
   */
  public static ITestNGMethod[] collectAndOrderMethods(
      List<ITestNGMethod> methods,
      boolean forTests,
      RunInfo runInfo,
      IAnnotationFinder finder,
      boolean unique,
      List<ITestNGMethod> outExcludedMethods,
      Comparator<ITestNGMethod> comparator) {
    List<ITestNGMethod> includedMethods = new ArrayList<>();
    TimeUtils.computeAndShowTime(
        "MethodGroupsHelper.collectMethodsByGroup()",
        () ->
            MethodGroupsHelper.collectMethodsByGroup(
                methods.toArray(new ITestNGMethod[0]),
                forTests,
                includedMethods,
                outExcludedMethods,
                runInfo,
                finder,
                unique));
    return TimeUtils.computeAndShowTime(
        "MethodGroupsHelper.sortMethods()",
        () -> sortMethods(forTests, includedMethods, comparator).toArray(new ITestNGMethod[] {}));
  }

  /**
   * Returns the methods in {@code methods} that the {@code dependsOnMethods} values of {@code m}
   * name.
   *
   * @param m the method.
   * @param methods the methods to search.
   * @return the methods that the values name.
   * @throws TestNGException when a value names no method, unless {@code m} ignores missing
   *     dependencies or always runs. It also throws when {@code m} is a configuration method, and
   *     the methods to search hold no other configuration method of the same kind. The two flags do
   *     not stop that case.
   */
  protected static ITestNGMethod[] findDependedUponMethods(
      ITestNGMethod m, List<ITestNGMethod> methods) {
    ITestNGMethod[] methodsArray = methods.toArray(new ITestNGMethod[0]);
    return findDependedUponMethods(m, methodsArray);
  }

  private static Pair<String, Predicate<ITestNGMethod>> filterToUse(ITestNGMethod m) {
    if (m.isBeforeMethodConfiguration()) {
      return new Pair<>("BeforeMethod", ITestNGMethod::isBeforeMethodConfiguration);
    }
    if (m.isAfterMethodConfiguration()) {
      return new Pair<>("AfterMethod", ITestNGMethod::isAfterMethodConfiguration);
    }
    if (m.isBeforeClassConfiguration()) {
      return new Pair<>("BeforeClass", ITestNGMethod::isBeforeClassConfiguration);
    }
    if (m.isAfterClassConfiguration()) {
      return new Pair<>("AfterClass", ITestNGMethod::isAfterClassConfiguration);
    }
    if (m.isBeforeTestConfiguration()) {
      return new Pair<>("BeforeTest", ITestNGMethod::isBeforeTestConfiguration);
    }
    if (m.isAfterTestConfiguration()) {
      return new Pair<>("AfterTest", ITestNGMethod::isAfterTestConfiguration);
    }
    if (m.isBeforeSuiteConfiguration()) {
      return new Pair<>("BeforeSuite", ITestNGMethod::isBeforeSuiteConfiguration);
    }
    if (m.isAfterSuiteConfiguration()) {
      return new Pair<>("AfterSuite", ITestNGMethod::isAfterSuiteConfiguration);
    }
    if (m.isBeforeGroupsConfiguration()) {
      return new Pair<>("BeforeGroups", ITestNGMethod::isBeforeGroupsConfiguration);
    }
    if (m.isAfterGroupsConfiguration()) {
      return new Pair<>("AfterGroups", ITestNGMethod::isAfterGroupsConfiguration);
    }
    return new Pair<>("Test", ITestNGMethod::isTest);
  }

  /**
   * Returns the methods in {@code incoming} that the {@code dependsOnMethods} values of {@code m}
   * name.
   *
   * @param m the method.
   * @param incoming the methods to search.
   * @return the methods that the values name.
   * @throws TestNGException when a value names no method, unless {@code m} ignores missing
   *     dependencies or always runs. It also throws when {@code m} is a configuration method, and
   *     the methods to search hold no other configuration method of the same kind. The two flags do
   *     not stop that case.
   */
  public static ITestNGMethod[] findDependedUponMethods(ITestNGMethod m, ITestNGMethod[] incoming) {
    return findDependedUponMethods(m, incoming, m.getMethodsDependedUpon());
  }

  /**
   * Returns the methods in {@code incoming} that one {@code dependsOnMethods} value of {@code m}
   * names (GITHUB-3201). {@link #findDependedUponMethods(ITestNGMethod, ITestNGMethod[])} returns
   * the methods of all the values.
   *
   * @param m the method.
   * @param incoming the methods to search.
   * @param dependency one of the values of {@link ITestNGMethod#getMethodsDependedUpon()} of {@code
   *     m}.
   * @return the methods that the value names.
   * @throws TestNGException when a value names no method, unless {@code m} ignores missing
   *     dependencies or always runs. It also throws when {@code m} is a configuration method, and
   *     the methods to search hold no other configuration method of the same kind. The two flags do
   *     not stop that case.
   */
  public static ITestNGMethod[] findDependedUponMethods(
      ITestNGMethod m, ITestNGMethod[] incoming, String dependency) {
    return findDependedUponMethods(m, incoming, new String[] {dependency});
  }

  /**
   * Returns the methods in {@code incoming} that the {@code dependsOnMethods} values of {@code m}
   * match. This is the one candidate matcher for a value: {@link #findDependedUponMethods} applies
   * the missing-dependency reporting to what it returns, and the group closure of {@link
   * MethodGroupsHelper#findGroupTransitiveClosure} adds what it returns to a run filtered by
   * groups, so a value names the same methods there that it brings into a run with no filter
   * (GITHUB-3679).
   *
   * <p>It reports no missing dependency: a value that names no method yields an empty list.
   *
   * @param m the method that carries the dependencies.
   * @param incoming the methods to search.
   * @param dependencies the {@code dependsOnMethods} values to match.
   * @return the matching methods, or an empty list.
   */
  static List<ITestNGMethod> matchDependedUponMethods(
      ITestNGMethod m, List<ITestNGMethod> incoming, String[] dependencies) {
    List<ITestNGMethod> matched = new ArrayList<>();
    if (dependencies.length == 0) {
      return matched;
    }
    boolean isConfiguration = isConfigurationMethod(m);
    ITestNGMethod[] methods =
        candidatePool(m, incoming.stream(), isConfiguration, filterToUse(m).second());
    if (methods.length == 0) {
      return matched;
    }
    for (String dependency : dependencies) {
      matched.addAll(matchDependency(m, methods, isConfiguration, dependency));
    }
    return matched;
  }

  private static ITestNGMethod[] findDependedUponMethods(
      ITestNGMethod m, ITestNGMethod[] incoming, String[] dependencies) {
    String canonicalMethodName = calculateMethodCanonicalName(m);
    Pair<String, Predicate<ITestNGMethod>> filterPair = filterToUse(m);
    String annotationType = filterPair.first();
    Predicate<ITestNGMethod> predicate = filterPair.second();

    boolean isConfiguration = isConfigurationMethod(m);
    ITestNGMethod[] methods = candidatePool(m, Arrays.stream(incoming), isConfiguration, predicate);
    if (isConfiguration && methods.length == 0) {
      String msg =
          String.format(
              "None of the dependencies of the method %s are annotated with [@%s].",
              canonicalMethodName, annotationType);
      throw new TestNGException(msg);
    }

    List<ITestNGMethod> vResult = new ArrayList<>();
    String regexp = null;
    for (String fullyQualifiedRegexp : dependencies) {
      if (null != fullyQualifiedRegexp) {
        // Escape $. In a value, it separates a nested class, and does not mean the end of a line.
        regexp = fullyQualifiedRegexp.replace("$", "\\$");
      }
      List<ITestNGMethod> matched =
          matchDependency(m, methods, isConfiguration, fullyQualifiedRegexp);
      if (!matched.isEmpty()) {
        vResult.addAll(matched);
        continue;
      }

      // The missing-dependency reporting, which the group closure does not use.
      if (m.ignoreMissingDependencies() || m.isAlwaysRun()) {
        continue;
      }
      Method maybeReferringTo = findMethodByName(m, regexp);
      if (maybeReferringTo != null) {
        String suffix = " or not included.";
        if (isConfiguration) {
          suffix = ".";
        }
        throw new TestNGException(
            canonicalMethodName
                + "() is depending on method "
                + maybeReferringTo
                + ", which is not annotated with @"
                + annotationType
                + suffix);
      }
      throw new TestNGException(canonicalMethodName + "() depends on nonexistent method " + regexp);
    } // end for

    return vResult.toArray(new ITestNGMethod[0]);
  }

  private static ITestNGMethod[] candidatePool(
      ITestNGMethod m,
      Stream<ITestNGMethod> incoming,
      boolean isConfiguration,
      Predicate<ITestNGMethod> predicate) {
    Stream<ITestNGMethod> others = incoming.filter(each -> !each.equals(m));
    if (isConfiguration) {
      // Keep the configuration methods of the same kind.
      others = others.filter(predicate);
    }
    return others.toArray(ITestNGMethod[]::new);
  }

  private static List<ITestNGMethod> matchDependency(
      ITestNGMethod m,
      ITestNGMethod[] methods,
      boolean isConfiguration,
      @Nullable String dependency) {
    if (dependency == null || methods.length == 0) {
      return new ArrayList<>();
    }
    ITestNGMethod[] candidates =
        isConfiguration
            ? methods
            : Arrays.stream(methods)
                .filter(each -> canBeNamedBy(dependency, each, m))
                .toArray(ITestNGMethod[]::new);
    Function<ITestNGMethod, String> nameOf =
        isConfiguration ? MethodHelper::calculateMethodCanonicalName : each -> nameToMatch(each, m);
    // Escape $. In a value, it separates a nested class, and does not mean the end of a line.
    String regexp = dependency.replace("$", "\\$");
    MatchResults results = matchMethod(candidates, regexp, nameOf);
    if (results.foundAtLeastAMethod) {
      return results.matchedMethods;
    }
    if (dependency.indexOf('.') == -1) {
      return results.matchedMethods;
    }
    return matchOnTestClass(candidates, dependency, effectiveTestClass(m), nameOf).matchedMethods;
  }

  /**
   * GITHUB-949. Tries a {@code dependsOnMethods} value that has a dot, and that names no method,
   * again on the test class. Each method goes by the name of the test class, also a method that the
   * class inherits. When the value starts with the name of the test class or of a superclass, the
   * rest is a pattern for the methods of the test class. A value that is a class name and a method
   * name, such as {@code com.example.Other.setup}, names the method of the test class with that
   * name. There the names of {@code nameOf} stay, so that a method that the test class inherits
   * does not take the place of the method of the other class. Any other value, or one that names no
   * method that way, is a pattern for the methods of the test class, such as {@code init.*} or
   * {@code init.[12]}.
   */
  private static MatchResults matchOnTestClass(
      ITestNGMethod[] candidates,
      String dependency,
      Class<?> testClass,
      Function<ITestNGMethod, String> nameOf) {
    String prefix = Pattern.quote(testClass.getName() + ".");
    Function<ITestNGMethod, String> byTestClass =
        each -> effectiveTestClass(each).getName() + "." + each.getMethodName();
    Class<?> named = classNamedBy(dependency, testClass);
    if (named != null) {
      String methodPart = dependency.substring(named.getName().length() + 1);
      return matchMethod(candidates, onTestClass(prefix, methodPart), byTestClass);
    }
    if (isQualifiedMethodName(dependency)) {
      String methodName = dependency.substring(dependency.lastIndexOf('.') + 1);
      MatchResults results =
          matchMethod(candidates, prefix + methodName.replace("$", "\\$"), nameOf);
      if (results.foundAtLeastAMethod) {
        return results;
      }
    }
    return matchMethod(candidates, onTestClass(prefix, dependency), byTestClass);
  }

  /**
   * Returns a pattern for the methods of the test class whose names {@code methodPattern} matches.
   * The group puts the name of the test class before each alternative of {@code methodPattern},
   * such as {@code init01|init.[12]}.
   */
  private static String onTestClass(String prefix, String methodPattern) {
    return prefix + "(?:" + methodPattern.replace("$", "\\$") + ")";
  }

  /** Returns whether {@code value} is Java identifiers joined by dots, such as {@code a.B.c}. */
  static boolean isQualifiedMethodName(String value) {
    for (String part : value.split("\\.", -1)) {
      if (part.isEmpty()
          || !Character.isJavaIdentifierStart(part.codePointAt(0))
          || !part.codePoints().skip(1).allMatch(Character::isJavaIdentifierPart)) {
        return false;
      }
    }
    return true;
  }

  /**
   * Returns {@code testClass}, or the superclass of it, whose name {@code dependency} starts with,
   * followed by a dot. Returns {@code null} when the value starts with the name of none of them.
   */
  private static @Nullable Class<?> classNamedBy(String dependency, Class<?> testClass) {
    Class<?> named = testClass;
    while (named != null && !dependency.startsWith(named.getName() + ".")) {
      named = named.getSuperclass();
    }
    return named;
  }

  /**
   * Returns the Java method that {@code regExp} names, so that the error message can say why it
   * does not match. When {@code regExp} has no class name, it uses the class that declares {@code
   * testngMethod}.
   *
   * @param testngMethod the method that has the {@code dependsOnMethods} value.
   * @param regExp the value, with or without a class name.
   */
  private static @Nullable Method findMethodByName(
      ITestNGMethod testngMethod, @Nullable String regExp) {
    if (regExp == null) {
      return null;
    }
    regExp = regExp.replace("\\$", "$");
    int lastDot = regExp.lastIndexOf('.');
    String className;
    String methodName;
    if (lastDot == -1) {
      className = testngMethod.getConstructorOrMethod().getDeclaringClass().getCanonicalName();
      methodName = regExp;
    } else {
      methodName = regExp.substring(lastDot + 1);
      className = regExp.substring(0, lastDot);
    }

    try {
      Class<?> c = Class.forName(className);
      for (Method m : c.getDeclaredMethods()) {
        if (methodName.equals(m.getName())) {
          return m;
        }
      }
    } catch (Exception e) {
      // Log the error only.
      Utils.log("MethodHelper", 3, "Caught exception while searching for methods using regex");
    }
    return null;
  }

  /**
   * Tells if the {@code @Test} annotation of {@code objectClass} enables it.
   *
   * @param objectClass the class.
   * @param finder the finder that reads the annotations.
   * @return {@code true} when the class is enabled, or has no {@code @Test} annotation.
   */
  public static boolean isEnabled(Class<?> objectClass, IAnnotationFinder finder) {
    ITestAnnotation testClassAnnotation = AnnotationHelper.findTest(finder, objectClass);
    return isEnabled(testClassAnnotation);
  }

  /**
   * Tells if {@code m} is enabled. Its {@code @Test} annotation decides. Without one, the
   * {@code @Test} annotation of its class decides.
   *
   * @param m the method.
   * @param finder the finder that reads the annotations.
   * @return {@code true} when the method is enabled, or neither has a {@code @Test} annotation.
   */
  public static boolean isEnabled(Method m, IAnnotationFinder finder) {
    ITestAnnotation annotation = AnnotationHelper.findTest(finder, m);

    // If no method annotation, look for one on the class
    if (null == annotation) {
      annotation = AnnotationHelper.findTest(finder, m.getDeclaringClass());
    }

    return isEnabled(annotation);
  }

  /**
   * Tells if {@code test} enables its method.
   *
   * @param test the annotation, or {@code null}.
   * @return {@code true} when {@code test} is {@code null} or enabled.
   */
  public static boolean isEnabled(@Nullable ITestOrConfiguration test) {
    return null == test || test.getEnabled();
  }

  /**
   * Tells if a before or after configuration annotation has {@code alwaysRun = true}.
   *
   * @param configurationAnnotation the annotation, or {@code null}.
   * @return {@code true} when the annotation is a before or after annotation with {@code alwaysRun
   *     = true}.
   */
  public static boolean isAlwaysRun(@Nullable IConfigurationAnnotation configurationAnnotation) {
    return null != configurationAnnotation
        && configurationAnnotation.getAlwaysRun()
        && (isBeforeConfiguration(configurationAnnotation)
            || isAfterConfiguration(configurationAnnotation));
  }

  /**
   * Tells if {@code alwaysRun} lets a configuration method run after an earlier method failed or
   * was skipped. That is what {@code alwaysRun} does on an {@code @After} method. On a
   * {@code @Before} method, it only makes TestNG ignore the group filters (GITHUB-1622).
   *
   * <p>The role comes from {@code method}, not from the annotation. TestNG merges all the
   * configuration annotations of one Java method into one annotation object. So a method with
   * {@code @BeforeMethod @AfterMethod(alwaysRun = true)} can run after a failure in its after role,
   * and not in its before role.
   *
   * @param method the configuration method, in the role in which TestNG runs it next.
   * @param annotation the annotation of the configuration method.
   * @return {@code true} when the method can run after a failure.
   */
  public static boolean canBypassConfigurationFailure(
      ITestNGMethod method, @Nullable IConfigurationAnnotation annotation) {
    return isAlwaysRun(annotation) && isInAnAfterRole(method);
  }

  private static boolean isInAnAfterRole(ITestNGMethod method) {
    return method.isAfterSuiteConfiguration()
        || method.isAfterTestConfiguration()
        || method.isAfterClassConfiguration()
        || method.isAfterMethodConfiguration()
        || method.isAfterGroupsConfiguration();
  }

  private static boolean isBeforeConfiguration(IConfigurationAnnotation annotation) {
    return annotation.getBeforeSuite()
        || annotation.getBeforeTest()
        || annotation.getBeforeTestClass()
        || annotation.getBeforeTestMethod()
        || annotation.getBeforeGroups().length != 0;
  }

  private static boolean isAfterConfiguration(IConfigurationAnnotation annotation) {
    return annotation.getAfterSuite()
        || annotation.getAfterTest()
        || annotation.getAfterTestClass()
        || annotation.getAfterTestMethod()
        || annotation.getAfterGroups().length != 0;
  }

  /**
   * Returns each method of the lists once, in no fixed order.
   *
   * @param methods the lists of methods.
   * @return a new list of the methods.
   */
  public static List<ITestNGMethod> uniqueMethodList(Collection<List<ITestNGMethod>> methods) {
    Set<ITestNGMethod> resultSet = new HashSet<>();

    for (List<ITestNGMethod> l : methods) {
      resultSet.addAll(l);
    }

    return new ArrayList<>(resultSet);
  }

  private static Graph<ITestNGMethod> topologicalSort(
      ITestNGMethod[] methods,
      List<ITestNGMethod> sequentialList,
      List<ITestNGMethod> parallelList,
      final Comparator<ITestNGMethod> comparator) {
    Graph<ITestNGMethod> result =
        new Graph<>((o1, o2) -> comparator.compare(o1.getObject(), o2.getObject()));

    if (methods.length == 0) {
      return result;
    }

    // Build the graph.

    Map<Object, List<ITestNGMethod>> testInstances = sortMethodsByInstance(methods);

    XmlTest xmlTest = null;

    for (ITestNGMethod m : methods) {
      if (xmlTest == null) {
        xmlTest = m.getXmlTest();
      }
      result.addNode(m);

      List<ITestNGMethod> predecessors = new ArrayList<>();

      String[] methodsDependedUpon = m.getMethodsDependedUpon();
      if (methodsDependedUpon.length > 0) {
        ITestNGMethod[] methodsNamed;
        // sortMethodsByInstance leaves NO_INSTANCE out of the map. So a method without an instance
        // finds no list here.
        List<ITestNGMethod> instanceMethods = testInstances.get(IInstanceIdentity.getInstanceId(m));
        if (instanceMethods != null) {
          try {
            // Look for the methods that m depends on among the methods of the same instance.
            methodsNamed = MethodHelper.findDependedUponMethods(m, instanceMethods);
          } catch (TestNGException e) {
            // m can depend on a method of another instance. Look among all the methods.
            methodsNamed = MethodHelper.findDependedUponMethods(m, methods);
          }
        } else {
          // Look among all the methods.
          methodsNamed = MethodHelper.findDependedUponMethods(m, methods);
        }
        predecessors.addAll(Arrays.asList(methodsNamed));
      }
      // Leave out @BeforeGroups and @AfterGroups methods. Here a group is searched among the
      // configuration methods of one kind, but a group names test methods. DynamicGraphHelper
      // gives the dependsOnGroups of a @BeforeGroups method to the tests of its group.
      boolean anyConfigExceptGroupConfigs =
          !(m.isBeforeGroupsConfiguration() || m.isAfterGroupsConfiguration());
      boolean isGroupAgnosticConfigMethod = !m.isTest() && anyConfigExceptGroupConfigs;
      if (isGroupAgnosticConfigMethod) {
        String[] groupsDependedUpon =
            Optional.ofNullable(m.getGroupsDependedUpon()).orElse(new String[0]);
        for (String group : groupsDependedUpon) {
          ITestNGMethod[] methodsThatBelongToGroup =
              MethodGroupsHelper.findMethodsThatBelongToGroup(m, methods, group);
          predecessors.addAll(Arrays.asList(methodsThatBelongToGroup));
        }
      }

      for (ITestNGMethod predecessor : predecessors) {
        result.addPredecessor(m, predecessor);
      }
    }

    result.topologicalSort();
    sequentialList.addAll(result.getStrictlySortedNodes());
    parallelList.addAll(result.getIndependentNodes());

    return result;
  }

  private static Comparator<ITestNGMethod> bubbleUpIndependentMethodsFirst() {
    return (a, b) -> {
      boolean aIsIndependent = isIndependent(a);
      boolean bIsIndependent = isIndependent(b);
      if (aIsIndependent && bIsIndependent) {
        // Both a and b are independent methods. So treat them as equal.
        return 0;
      }
      if (aIsIndependent) {
        // First method is independent. So a should come before b.
        return -1;
      }
      if (bIsIndependent) {
        // Second method is independent. So a should come after b.
        return 1;
      }
      // Both a and b are dependent methods. So treat them as equal
      return 0;
    };
  }

  private static boolean isIndependent(ITestNGMethod tm) {
    return tm.getMethodsDependedUpon().length == 0 && tm.getGroupsDependedUpon().length == 0;
  }

  /**
   * Groups the methods by their instance id. The search for a dependency then looks at the methods
   * of the same instance first. A method without an instance is left out.
   *
   * @param methods the methods.
   * @return the methods, by instance id.
   */
  private static Map<Object, List<ITestNGMethod>> sortMethodsByInstance(ITestNGMethod[] methods) {
    // Group by the instance id, not the instance. So building the graph does not create a lazy
    // @Factory instance.
    return Arrays.stream(methods)
        .parallel()
        .filter(IInstanceIdentity::carriesInstance)
        .collect(Collectors.groupingBy(IInstanceIdentity::getInstanceId, Collectors.toList()));
  }

  /**
   * Returns the name that a {@code dependsOnMethods} value matches: the name of the class that
   * declares the method, a dot, and the name of the method.
   *
   * @param m the method.
   * @return the name.
   */
  protected static String calculateMethodCanonicalName(ITestNGMethod m) {
    return calculateMethodCanonicalName(m.getConstructorOrMethod().requireMethod());
  }

  private static String calculateMethodCanonicalName(Method m) {
    String result = CANONICAL_NAME_CACHE.get(m);
    if (result != null) {
      return result;
    }

    String packageName = m.getDeclaringClass().getName() + "." + m.getName();

    // Try to find the method on this class or parents
    Class<?> cls = m.getDeclaringClass();
    while (cls != Object.class) {
      try {
        if (cls.getDeclaredMethod(m.getName(), m.getParameterTypes()) != null) {
          packageName = cls.getName();
          break;
        }
      } catch (Exception e) {
        // ignore
      }
      cls = cls.getSuperclass();
    }

    result = packageName + "." + m.getName();
    CANONICAL_NAME_CACHE.put(m, result);
    return result;
  }

  private static List<ITestNGMethod> sortMethods(
      boolean forTests, List<ITestNGMethod> allMethods, Comparator<ITestNGMethod> comparator) {
    // The priority of a configuration method comes before the order that -Dtestng.order selects.
    // So @BeforeX(priority) works as @Test(priority) does. TestMethodComparator applies the
    // priority of a test method at run time, without MethodSorting. TestNG runs the configuration
    // methods in the order of this list, so this is the only place where their priority can act.
    // The default order already starts with the priority. So this changes only the "methods" and
    // "none" orders, and only when a method has a priority other than 0.
    Comparator<ITestNGMethod> effectiveComparator =
        forTests ? comparator : MethodSorting.BY_PRIORITY.thenComparing(comparator);
    List<ITestNGMethod> sl = new ArrayList<>();
    List<ITestNGMethod> pl = new ArrayList<>();
    ITestNGMethod[] allMethodsArray = allMethods.toArray(new ITestNGMethod[0]);

    // Make configuration methods follow the class hierarchy: the base classes first for before
    // methods, and the subclasses first for after methods.
    if (!forTests && allMethodsArray.length > 0) {
      ITestNGMethod m = allMethodsArray[0];
      boolean before =
          m.isBeforeClassConfiguration()
              || m.isBeforeMethodConfiguration()
              || m.isBeforeSuiteConfiguration()
              || m.isBeforeTestConfiguration();
      MethodInheritance.fixMethodInheritance(allMethodsArray, before);

      // When configuration methods use dependsOnMethods, the order in which TestNG finds them can
      // cause failures, mostly through their fully qualified names. So put the configuration
      // methods without dependencies first, and the methods with dependencies after them. Then the
      // topological sort works.

      allMethodsArray =
          Arrays.stream(allMethodsArray)
              .sorted(bubbleUpIndependentMethodsFirst())
              .toArray(ITestNGMethod[]::new);
    }

    topologicalSort(allMethodsArray, sl, pl, effectiveComparator);

    List<ITestNGMethod> result = new ArrayList<>();
    result.addAll(sl);
    result.addAll(pl);
    return result;
  }

  /**
   * Returns the methods that {@code method} depends on, direct or not. They come from two places:
   *
   * <ul>
   *   <li>The predecessors of a method in the graph. They come from {@code dependsOnMethods}. For a
   *       configuration method, they also come from {@code dependsOnGroups}. This is not so for a
   *       {@code @BeforeGroups} or an {@code @AfterGroups} method.
   *   <li>The test methods of each {@code dependsOnGroups} group of a test method. The graph does
   *       not hold these, because {@code DynamicGraphHelper} handles them at run time. So this
   *       method finds them itself. {@code FailedReporter} needs them, so that testng-failed.xml
   *       keeps a member of the group that passed.
   * </ul>
   *
   * <p>The search reads only the direct predecessors in the graph, and follows the chain itself. It
   * follows the members of a group the same way, so their own dependencies are in the result too.
   *
   * @param method the method.
   * @param methods the methods of the graph.
   * @param comparator the order that the graph uses.
   * @return the methods that {@code method} depends on.
   */
  public static List<ITestNGMethod> getMethodsDependedUpon(
      ITestNGMethod method, ITestNGMethod[] methods, Comparator<ITestNGMethod> comparator) {
    Graph<ITestNGMethod> g = GRAPH_CACHE.get(methods);
    if (g == null) {
      List<ITestNGMethod> parallelList = new ArrayList<>();
      List<ITestNGMethod> sequentialList = new ArrayList<>();
      g = topologicalSort(methods, sequentialList, parallelList, comparator);
      GRAPH_CACHE.put(methods, g);
    }

    LinkedHashSet<ITestNGMethod> result = new LinkedHashSet<>();
    Deque<ITestNGMethod> work = new ArrayDeque<>();
    Set<ITestNGMethod> seen = new HashSet<>();
    seen.add(method);
    work.add(method);
    while (!work.isEmpty()) {
      ITestNGMethod current = work.removeFirst();
      for (ITestNGMethod predecessor : directPredecessors(g, current)) {
        enqueueDependency(predecessor, result, seen, work);
      }
      if (!current.isTest()) {
        continue;
      }
      String[] groupsDependedUpon =
          Optional.ofNullable(current.getGroupsDependedUpon()).orElse(new String[0]);
      for (String group : groupsDependedUpon) {
        ITestNGMethod[] groupMembers =
            MethodGroupsHelper.findMethodsThatBelongToGroup(current, methods, group);
        for (ITestNGMethod groupMember : groupMembers) {
          if (groupMember.isTest() && !groupMember.equals(current)) {
            enqueueDependency(groupMember, result, seen, work);
          }
        }
      }
    }
    return new ArrayList<>(result);
  }

  private static void enqueueDependency(
      ITestNGMethod candidate,
      Set<ITestNGMethod> result,
      Set<ITestNGMethod> seen,
      Deque<ITestNGMethod> work) {
    if (seen.add(candidate)) {
      result.add(candidate);
      work.add(candidate);
    }
  }

  // A method that an interceptor added can be missing from the graph.
  private static Collection<ITestNGMethod> directPredecessors(
      Graph<ITestNGMethod> graph, ITestNGMethod method) {
    try {
      return graph.getPredecessors(method);
    } catch (TestNGException ignored) {
      return List.of();
    }
  }

  // TODO: Return the list, and do not change the parameter methodList.
  /**
   * Sets {@code testCls} as the test class of each method.
   *
   * @param methods the methods.
   * @param testCls the test class.
   * @param methodList receives each method, or {@code null}.
   */
  public static void fixMethodsWithClass(
      ITestNGMethod[] methods, ITestClass testCls, @Nullable List<ITestNGMethod> methodList) {
    for (ITestNGMethod itm : methods) {
      itm.setTestClass(testCls);

      if (methodList != null) {
        methodList.add(itm);
      }
    }
  }

  /**
   * Wraps each method in a {@link MethodInstance}.
   *
   * @param sl the methods.
   * @return a new list of the wrapped methods, in the same order.
   */
  public static List<IMethodInstance> methodsToMethodInstances(List<ITestNGMethod> sl) {
    return sl.stream().map(MethodInstance::new).collect(Collectors.toList());
  }

  /**
   * Returns the method of each method instance.
   *
   * @param methodInstances the method instances.
   * @return a new list of the methods, in the same order.
   */
  public static List<ITestNGMethod> methodInstancesToMethods(
      List<IMethodInstance> methodInstances) {
    return methodInstances.stream().map(IMethodInstance::getMethod).collect(Collectors.toList());
  }

  /**
   * Prints the test methods and the configuration methods that TestNG invoked. It prints nothing
   * when the verbosity is below 3.
   *
   * @param methods the methods.
   * @param currentVerbosity the verbosity of the run.
   */
  public static void dumpInvokedMethodInfoToConsole(ITestNGMethod[] methods, int currentVerbosity) {
    if (currentVerbosity < 3) {
      return;
    }
    System.out.println("===== Invoked methods");
    Arrays.stream(methods)
        .filter(m -> m instanceof IInvocationStatus)
        .filter(m -> ((IInvocationStatus) m).getInvocationTime() > 0)
        .forEach(
            im -> {
              if (im.isTest()) {
                System.out.print("    ");
              } else if (isConfigurationMethod(im)) {
                System.out.print("  ");
              } else {
                return;
              }
              System.out.println(String.valueOf(im));
            });
    System.out.println("=====");
  }

  /**
   * Nested-class methods stay out of regex {@code dependsOnMethods} matching (GITHUB-141), but a
   * nested test class must still see its own siblings (GITHUB-3222), including methods inherited
   * onto that nested class. From another class, a value names a method of a nested test class with
   * the binary name of that class, such as {@code com.example.Outer$Inner.method} (GITHUB-3626).
   * When the class of the dependant extends the nested class, the nested class stays out, and the
   * value names the method of the class of the dependant. {@code BaseTestMethod} qualifies an
   * unqualified value with the class that declares the method, which can be that nested class.
   */
  private static boolean canBeNamedBy(
      String dependency, ITestNGMethod candidate, ITestNGMethod dependant) {
    if (!isOfAnotherNestedClass(candidate, dependant)) {
      return true;
    }
    Class<?> candidateClass = effectiveTestClass(candidate);
    return !candidateClass.isAssignableFrom(effectiveTestClass(dependant))
        && dependency.startsWith(candidateClass.getName() + ".");
  }

  /**
   * Returns the name that {@code matchMethod} compares a {@code dependsOnMethods} value with. A
   * method of another nested test class goes by the binary name of that class, also when the class
   * inherits the method. Any other method goes by its canonical name, which names the class that
   * declares it.
   */
  private static String nameToMatch(ITestNGMethod candidate, ITestNGMethod dependant) {
    return isOfAnotherNestedClass(candidate, dependant)
        ? effectiveTestClass(candidate).getName() + "." + candidate.getMethodName()
        : calculateMethodCanonicalName(candidate);
  }

  private static boolean isOfAnotherNestedClass(ITestNGMethod candidate, ITestNGMethod dependant) {
    Class<?> candidateClass = effectiveTestClass(candidate);
    return Objects.nonNull(candidateClass.getEnclosingClass())
        && !candidateClass.equals(effectiveTestClass(dependant));
  }

  private static Class<?> effectiveTestClass(ITestNGMethod method) {
    ITestClass testClass = method.getTestClass();
    if (testClass != null) {
      return testClass.getRealClass();
    }
    return method.getRealClass();
  }

  private static boolean isConfigurationMethod(ITestNGMethod tm) {
    return tm.isBeforeSuiteConfiguration()
        || tm.isAfterSuiteConfiguration()
        || tm.isBeforeTestConfiguration()
        || tm.isAfterTestConfiguration()
        || tm.isBeforeClassConfiguration()
        || tm.isAfterClassConfiguration()
        || tm.isBeforeGroupsConfiguration()
        || tm.isAfterGroupsConfiguration()
        || tm.isBeforeMethodConfiguration()
        || tm.isAfterMethodConfiguration();
  }

  /**
   * Returns the canonical name of a method of {@code methodClass} with the name {@code methodName}.
   * Inherited methods count too. When several methods have that name, the choice among them is not
   * fixed. See {@link #calculateMethodCanonicalName(ITestNGMethod)}.
   *
   * @param methodClass the class.
   * @param methodName the name of the method.
   * @return the canonical name, or {@code null} when the class has no such method.
   */
  protected static @Nullable String calculateMethodCanonicalName(
      Class<?> methodClass, String methodName) {
    Set<Method> methods = ClassHelper.getAvailableMethods(methodClass); // TESTNG-139
    return methods.stream()
        .filter(method -> methodName.equals(method.getName()))
        .findFirst()
        .map(MethodHelper::calculateMethodCanonicalName)
        .orElse(null);
  }

  /**
   * Removes the methods from the cache of canonical names.
   *
   * @param methods the methods. A {@code null} element is skipped.
   */
  public static void clear(Stream<Method> methods) {
    methods.filter(Objects::nonNull).forEach(CANONICAL_NAME_CACHE::remove);
  }

  /**
   * Returns the time-out of {@code tm}: its {@code timeOut} when it is above 0, else its {@code
   * invocationTimeOut}.
   *
   * @param tm the method.
   * @return the time-out, in milliseconds.
   */
  public static long calculateTimeOut(ITestNGMethod tm) {
    return tm.getTimeOut() > 0 ? tm.getTimeOut() : tm.getInvocationTimeOut();
  }

  private static MatchResults matchMethod(
      ITestNGMethod[] methods, String regexp, Function<ITestNGMethod, String> nameOf) {
    MatchResults results = new MatchResults();
    boolean usePackage = regexp.indexOf('.') != -1;
    Pattern pattern = Pattern.compile(regexp);
    for (ITestNGMethod method : methods) {
      ConstructorOrMethod thisMethod = method.getConstructorOrMethod();
      String thisMethodName = thisMethod.getName();
      String methodName = usePackage ? nameOf.apply(method) : thisMethodName;
      Pair<String, String> cacheKey = Pair.create(regexp, methodName);
      boolean match =
          MATCH_CACHE.computeIfAbsent(cacheKey, key -> pattern.matcher(methodName).matches());
      if (match) {
        results.matchedMethods.add(method);
        results.foundAtLeastAMethod = true;
      }
    }
    return results;
  }

  private static class MatchResults {
    private final List<ITestNGMethod> matchedMethods = new ArrayList<>();
    private boolean foundAtLeastAMethod = false;
  }
}
