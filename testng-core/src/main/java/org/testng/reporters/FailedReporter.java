package org.testng.reporters;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.testng.IReporter;
import org.testng.ISuite;
import org.testng.ISuiteResult;
import org.testng.ITestClass;
import org.testng.ITestContext;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.collections.Lists;
import org.testng.internal.ConstructorOrMethod;
import org.testng.internal.LiteWeightTestNGMethod;
import org.testng.internal.MethodHelper;
import org.testng.internal.MethodSorting;
import org.testng.internal.RuntimeBehavior;
import org.testng.internal.Utils;
import org.testng.internal.reporters.ReportPathResolver;
import org.testng.xml.XmlClass;
import org.testng.xml.XmlInclude;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;

/**
 * This reporter is responsible for creating testng-failed.xml
 *
 * @author <a href="mailto:cedric@beust.com">Cedric Beust</a>
 * @author <a href='mailto:the_mindstorm[at]evolva[dot]ro'>Alexandru Popescu</a>
 */
public class FailedReporter implements IReporter {
  public static final String TESTNG_FAILED_XML = "testng-failed.xml";

  private @Nullable XmlSuite m_xmlSuite;
  private final Map<String, Map<Object, MethodInvocationKey>> keyCache = new ConcurrentHashMap<>();

  public FailedReporter() {}

  @SuppressWarnings("unused")
  public FailedReporter(XmlSuite xmlSuite) {
    m_xmlSuite = xmlSuite;
  }

  @Override
  public void generateReport(
      List<XmlSuite> xmlSuites, List<ISuite> suites, String outputDirectory) {
    for (ISuite suite : suites) {
      generateFailureSuite(suite.getXmlSuite(), suite, outputDirectory);
    }
  }

  protected void generateFailureSuite(XmlSuite xmlSuite, ISuite suite, String outputDir) {
    XmlSuite failedSuite = xmlSuite.shallowCopy();
    failedSuite.setName("Failed suite [" + xmlSuite.getName() + "]");
    m_xmlSuite = failedSuite;

    Map<String, ISuiteResult> results = suite.getResults();

    for (Map.Entry<String, ISuiteResult> entry : results.entrySet()) {
      ISuiteResult suiteResult = entry.getValue();
      ITestContext testContext = suiteResult.getTestContext();

      boolean shouldWriteIntoFile = generateXmlTest(testContext);
      XmlTest current = testContext.getCurrentXmlTest();
      failedSuite
          .getTests()
          .removeIf(it -> !shouldWriteIntoFile && it.getName().equals(current.getName()));
      clearKeyCache(testContext);
    }

    if (null != failedSuite.getTests() && !failedSuite.getTests().isEmpty()) {
      if (xmlSuite.getParentSuite() != null
          && !xmlSuite.getParentSuite().getLocalListeners().isEmpty()) {
        List<String> merged =
            Lists.merge(failedSuite.getListeners(), xmlSuite.getParentSuite().getListeners());
        failedSuite.setListeners(merged);
      }
      ReportPathResolver.validateDirectory(suite.getOutputDirectory());
      Utils.writeUtf8File(outputDir, TESTNG_FAILED_XML, failedSuite.toXml());
      Utils.writeUtf8File(suite.getOutputDirectory(), TESTNG_FAILED_XML, failedSuite.toXml());
    }
  }

  private void clearKeyCache(ITestContext ctx) {
    keyCache.remove(ctx.getName());
  }

  private static MethodInvocationKey key(ITestResult it) {
    ITestNGMethod method = it.getMethod();
    return new MethodInvocationKey(method, it.getParameters(), method.getCurrentInvocationCount());
  }

  private static Map<Object, MethodInvocationKey> buildMap(Set<ITestResult> passed) {
    return passed
        .parallelStream()
        .map(FailedReporter::key)
        .collect(
            Collectors.toUnmodifiableMap(Function.identity(), Function.identity(), (s1, s2) -> s1));
  }

  private boolean isFlakyTest(Set<ITestResult> passed, ITestResult result) {
    String ctxKey = Utils.requireTestContextOf(result).getName();
    MethodInvocationKey individualKey = key(result);
    return keyCache.computeIfAbsent(ctxKey, k -> buildMap(passed)).containsKey(individualKey);
  }

  private boolean generateXmlTest(ITestContext context) {
    XmlTest xmlTest = context.getCurrentXmlTest();
    Set<ITestResult> failedTests = context.getFailedTests().getAllResults();
    Set<ITestResult> skippedTests = context.getSkippedTests().getAllResults();
    // Note:  we can have skipped tests and no failed tests
    // if a method depends on nonexistent groups
    if (skippedTests.isEmpty() && failedTests.isEmpty()) {
      return false;
    }
    Set<ITestNGMethod> methodsToReRun = new HashSet<>();
    Set<ITestResult> passedTests = context.getPassedTests().getAllResults();

    // Get the transitive closure of all the failed methods and the methods
    // they depend on
    Set<ITestResult> allTests = new HashSet<>();
    allTests.addAll(failedTests);
    allTests.addAll(skippedTests);
    ITestNGMethod[] allTestMethods = context.getAllTestMethods();
    for (ITestResult failedTest : allTests) {
      ITestNGMethod current = failedTest.getMethod();
      if (!current.isTest()) { // Don't count configuration methods
        continue;
      }
      boolean repetitiveTest = current.getInvocationCount() > 0;
      boolean isDataDriven = current.isDataDriven();
      if ((repetitiveTest || isDataDriven) && isFlakyTest(passedTests, failedTest)) {
        continue;
      }
      methodsToReRun.add(current);
      List<ITestNGMethod> methodsDependedUpon =
          MethodHelper.getMethodsDependedUpon(current, allTestMethods, MethodSorting.basedOn());

      for (ITestNGMethod m : methodsDependedUpon) {
        if (m.isTest()) {
          methodsToReRun.add(m);
        }
      }
    }

    //
    // Now we have all the right methods.  Go through the list of
    // all the methods that were run and only pick those that are
    // in the methodToReRun map.  Since the methods are already
    // sorted, we don't need to sort them again.
    //
    List<ITestNGMethod> result = new ArrayList<>();
    Set<ITestNGMethod> relevantConfigs = new HashSet<>();
    for (ITestNGMethod m : allTestMethods) {
      if (RuntimeBehavior.isMemoryFriendlyMode()) {
        // We are doing this because the `m` would not be of type
        // LiteWeightTestNGMethod and hence the hashCode() and equals()
        // computation would be different.
        m = new LiteWeightTestNGMethod(m);
      }
      if (methodsToReRun.contains(m)) {
        result.add(m);
        getAllApplicableConfigs(relevantConfigs, Utils.requireTestClassOf(m));
        getAllGroupApplicableConfigs(context, relevantConfigs, m);
      }
    }

    if (methodsToReRun.isEmpty()) {
      return false;
    }

    Set<ITestNGMethod> upstreamConfigFailures =
        Stream.of(
                context.getFailedConfigurations().getAllMethods(),
                context.getSkippedConfigurations().getAllMethods())
            .flatMap(Collection::stream)
            .filter(FailedReporter::isNotClassLevelConfigurationMethod)
            .collect(Collectors.toSet());
    result.addAll(upstreamConfigFailures);
    result.addAll(relevantConfigs);
    createXmlTest(context, result, xmlTest);
    return true;
  }

  private static boolean isNotClassLevelConfigurationMethod(ITestNGMethod each) {
    return each.isBeforeSuiteConfiguration()
        || each.isAfterSuiteConfiguration()
        || each.isBeforeTestConfiguration()
        || each.isAfterTestConfiguration()
        || each.isBeforeGroupsConfiguration()
        || each.isAfterGroupsConfiguration();
  }

  private static void getAllApplicableConfigs(Set<ITestNGMethod> configs, ITestClass iTestClass) {
    configs.addAll(Arrays.asList(iTestClass.getBeforeSuiteMethods()));
    configs.addAll(Arrays.asList(iTestClass.getAfterSuiteMethods()));
    configs.addAll(Arrays.asList(iTestClass.getBeforeTestConfigurationMethods()));
    configs.addAll(Arrays.asList(iTestClass.getAfterTestConfigurationMethods()));
    configs.addAll(Arrays.asList(iTestClass.getBeforeTestMethods()));
    configs.addAll(Arrays.asList(iTestClass.getAfterTestMethods()));
    configs.addAll(Arrays.asList(iTestClass.getBeforeClassMethods()));
    configs.addAll(Arrays.asList(iTestClass.getAfterClassMethods()));
  }

  private static void getAllGroupApplicableConfigs(
      ITestContext context, Set<ITestNGMethod> relevantConfigs, ITestNGMethod m) {
    context.getPassedConfigurations().getAllMethods().stream()
        .filter(
            method ->
                relevantConfigs.stream()
                    .map(ITestNGMethod::getConstructorOrMethod)
                    .map(ConstructorOrMethod::requireMethod)
                    .noneMatch(
                        configMethod ->
                            method.getConstructorOrMethod().requireMethod().equals(configMethod)))
        .filter(method -> method.getGroups().length > 0)
        .filter(
            method ->
                context.getPassedTests().getAllMethods().stream()
                    .map(ITestNGMethod::getInstance)
                    .noneMatch(i -> i.equals(method.getInstance())))
        .filter(
            method ->
                Arrays.stream(m.getGroups())
                    .anyMatch(group -> Arrays.asList(method.getGroups()).contains(group)))
        .forEach(relevantConfigs::add);
  }

  /** Generate testng-failed.xml */
  private void createXmlTest(
      ITestContext context, List<ITestNGMethod> methods, XmlTest srcXmlTest) {
    XmlTest xmlTest =
        new XmlTest(Objects.requireNonNull(m_xmlSuite, "No failure suite is being generated"));
    xmlTest.setName(context.getName() + "(failed)");
    xmlTest.setScript(srcXmlTest.getScript());
    xmlTest.setIncludedGroups(srcXmlTest.getIncludedGroups());
    xmlTest.setExcludedGroups(srcXmlTest.getExcludedGroups());
    // The methods a failed method depends on through a <dependencies> group are run again with it,
    // and the dependency has to hold: otherwise the method runs, in any order, when they fail.
    xmlTest.setXmlDependencyGroups(new HashMap<>(srcXmlTest.getXmlDependencyGroups()));
    xmlTest.setParallel(srcXmlTest.getParallel());
    // The time-out of a <test> applies to each of its methods. Without it, a method that failed
    // because it timed out would pass when testng-failed.xml runs it again. The copy of the suite
    // already holds the time-out of the suite.
    String timeOut = srcXmlTest.getTimeOut();
    if (timeOut != null && !timeOut.equals(srcXmlTest.getSuite().getTimeOut())) {
      xmlTest.setTimeOut(Long.parseLong(timeOut));
    }
    xmlTest.setParameters(srcXmlTest.getLocalParameters());
    List<XmlClass> xmlClasses = createXmlClasses(methods, srcXmlTest);
    xmlTest.setXmlClasses(xmlClasses);
  }

  /**
   * @param methods The methods we want to represent
   * @param srcXmlTest The {@link XmlTest} object that represents the source.
   * @return A list of XmlClass objects (each representing a <class> tag) based on the parameter
   *     methods
   */
  private List<XmlClass> createXmlClasses(List<ITestNGMethod> methods, XmlTest srcXmlTest) {
    List<XmlClass> result = new ArrayList<>();
    Map<Class<?>, Set<ITestNGMethod>> methodsMap = new HashMap<>();

    for (ITestNGMethod m : methods) {
      Object instances = m.getInstance();
      Class<?> clazz = instances == null ? m.getRealClass() : instances.getClass();
      Set<ITestNGMethod> methodList = methodsMap.computeIfAbsent(clazz, k -> new HashSet<>());
      methodList.add(m);
    }

    // Store parameters per XmlClass

    Map<String, Map<String, String>> classParameters = new HashMap<>();
    for (XmlClass c : srcXmlTest.getClasses()) {
      classParameters.put(c.getName(), c.getLocalParameters());
    }

    int index = 0;
    for (Map.Entry<Class<?>, Set<ITestNGMethod>> entry : methodsMap.entrySet()) {
      Class<?> clazz = entry.getKey();
      Set<ITestNGMethod> methodList = entry.getValue();
      // @author Borojevic
      // Need to check all the methods, not just @Test ones.
      XmlClass xmlClass = new XmlClass(clazz.getName(), index++, false /* don't load classes */);

      Map<ConstructorOrMethod, List<ITestNGMethod>> group =
          methodList.stream().collect(Collectors.groupingBy(ITestNGMethod::getConstructorOrMethod));

      List<XmlInclude> groupedByMethodNames =
          group.values().stream()
              .map(each -> asXmlIncludes(each, srcXmlTest))
              .map(
                  each -> {
                    if (each.size() > 1) {
                      XmlInclude tmpMethodName = each.get(0);
                      mergeAxis(
                          each,
                          XmlInclude::getInvocationNumbers,
                          tmpMethodName::addInvocationNumbers);
                      mergeAxis(
                          each,
                          XmlInclude::getFactoryInstances,
                          tmpMethodName::addFactoryInstances);
                      return Collections.singletonList(tmpMethodName);
                    }
                    return each;
                  })
              .flatMap(Collection::stream)
              .collect(Collectors.toList());

      xmlClass.setIncludedMethods(groupedByMethodNames);
      xmlClass.setParameters(
          classParameters.getOrDefault(
              xmlClass.getName(),
              classParameters.values().stream()
                  .flatMap(map -> map.entrySet().stream())
                  .collect(
                      Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (v1, v2) -> v2))));
      result.add(xmlClass);
    }

    return result;
  }

  /**
   * Get local parameters of one include method from origin test xml.
   *
   * @param srcXmlTest The {@link XmlTest} object that represents the source.
   * @param method the method we want to find its parameters
   * @return local parameters belong to one test method.
   */
  private static Map<String, String> findMethodLocalParameters(
      XmlTest srcXmlTest, ITestNGMethod method) {
    Class<?> clazz = method.getRealClass();

    for (XmlClass c : srcXmlTest.getClasses()) {
      if (clazz == c.getSupportClass()) {
        for (XmlInclude xmlInclude : c.getIncludedMethods()) {
          if (xmlInclude.getName().equals(method.getMethodName())) {
            return xmlInclude.getLocalParameters();
          }
        }
      }
    }

    return Collections.emptyMap();
  }

  /**
   * Unions one list-valued axis of an &lt;include&gt; across the group that shares a method name,
   * so the retained tag carries every failure of that method. Re-adding the retained tag's own
   * values is a no-op: both setters add into a set.
   */
  private static void mergeAxis(
      List<XmlInclude> group,
      Function<XmlInclude, List<Integer>> reader,
      Consumer<List<Integer>> writer) {
    writer.accept(
        new ArrayList<>(
            group.stream().map(reader).flatMap(List::stream).collect(Collectors.toSet())));
  }

  private static List<XmlInclude> asXmlIncludes(List<ITestNGMethod> methods, XmlTest srcXmlTest) {
    AtomicInteger i = new AtomicInteger(0);
    return methods.stream()
        .map(
            m -> {
              XmlInclude methodName =
                  new XmlInclude(
                      m.getMethodName(), m.getFailedInvocationNumbers(), i.getAndIncrement());
              // All the instances of one factory powered class collapse into a single <class> tag,
              // so without this the regenerated suite could not say which of them failed.
              m.getFactoryInstance()
                  .ifPresent(
                      it ->
                          methodName.addFactoryInstances(Collections.singletonList(it.getIndex())));
              methodName.setParameters(findMethodLocalParameters(srcXmlTest, m));
              return methodName;
            })
        .collect(Collectors.toList());
  }
}
