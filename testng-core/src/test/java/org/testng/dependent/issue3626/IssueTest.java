package org.testng.dependent.issue3626;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import org.testng.IInvokedMethod;
import org.testng.IInvokedMethodListener;
import org.testng.ITestContext;
import org.testng.ITestListener;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.dependent.samples.issue3626.AlwaysRunSample;
import org.testng.dependent.samples.issue3626.IgnoreMissingSample;
import org.testng.dependent.samples.issue3626.InheritedUpstreamSample;
import org.testng.dependent.samples.issue3626.LocalValueSample;
import org.testng.dependent.samples.issue3626.MissingUpstreamSample;
import org.testng.dependent.samples.issue3626.MixedValuesSample;
import org.testng.dependent.samples.issue3626.NestedBaseInheritingSample;
import org.testng.dependent.samples.issue3626.NestedBaseOwner;
import org.testng.dependent.samples.issue3626.NestedBaseSubclassSample;
import org.testng.dependent.samples.issue3626.NestedUpstreamSample;
import org.testng.dependent.samples.issue3626.OuterPatternSample;
import org.testng.dependent.samples.issue3626.SiblingUpstreamSample;
import org.testng.dependent.samples.issue3626.TopLevelUpstream;
import org.testng.dependent.samples.issue3626.TopLevelValueSample;
import org.testng.internal.MethodHelper;
import org.testng.xml.XmlSuite;
import test.SimpleBaseTest;

/**
 * GITHUB-3626. A {@code dependsOnMethods} value that starts with the binary name of a static nested
 * class, such as {@code com.example.Outer$Inner.method}, names a method of that class.
 */
public class IssueTest extends SimpleBaseTest {

  @DataProvider
  public static Object[][] parallelModes() {
    return new Object[][] {{XmlSuite.ParallelMode.NONE}, {XmlSuite.ParallelMode.METHODS}};
  }

  @Test(description = "GITHUB-3626", dataProvider = "parallelModes")
  public void outerClassDependsOnAMethodOfItsNestedClass(XmlSuite.ParallelMode parallel) {
    assertWaitsForUpstream(new Run(parallel, NestedUpstreamSample.class), "NestedUpstreamSample");
  }

  @Test(description = "GITHUB-3626", dataProvider = "parallelModes")
  public void nestedClassDependsOnAMethodOfASiblingNestedClass(XmlSuite.ParallelMode parallel) {
    assertWaitsForUpstream(new Run(parallel, SiblingUpstreamSample.class), "Downstream");
  }

  @Test(description = "GITHUB-3626", dataProvider = "parallelModes")
  public void valueNamesANestedClassThatInheritsTheMethod(XmlSuite.ParallelMode parallel) {
    assertWaitsForUpstream(
        new Run(parallel, InheritedUpstreamSample.class), "InheritedUpstreamSample");
  }

  @Test(description = "GITHUB-3626", dataProvider = "parallelModes")
  public void alwaysRunRunsAfterAFailingMethodOfANestedClass(XmlSuite.ParallelMode parallel) {
    Run run = new Run(parallel, AlwaysRunSample.class);
    assertThat(names(run.results.getPassedTests()))
        .containsExactly("AlwaysRunSample.afterFailingUpstream");
    assertThat(names(run.results.getFailedTests())).containsExactly("Upstream.fails");
    assertThat(run.results.getSkippedTests()).isEmpty();
    assertThat(run.events)
        .containsSubsequence("end Upstream.fails", "start AlwaysRunSample.afterFailingUpstream");
  }

  @Test(description = "GITHUB-3626")
  public void ignoreMissingDependenciesKeepsAValueThatNamesANestedClass() {
    Run run = new Run(XmlSuite.ParallelMode.NONE, IgnoreMissingSample.class);
    assertThat(run.results.getPassedTests()).isEmpty();
    assertThat(names(run.results.getFailedTests())).containsExactly("Upstream.fails");
    assertThat(names(run.results.getSkippedTests()))
        .containsExactly("IgnoreMissingSample.afterFailingUpstream");
  }

  @Test(description = "GITHUB-3626")
  public void ignoreMissingDependenciesLeavesOutAValueThatMatchesNoMethod() {
    Run run = new Run(XmlSuite.ParallelMode.NONE, MissingUpstreamSample.class);
    assertThat(names(run.results.getPassedTests()))
        .containsExactlyInAnyOrder(
            "MissingUpstreamSample.afterMissingMethod", "MissingUpstreamSample.afterMissingClass");
    assertThat(names(run.results.getFailedTests())).containsExactly("Upstream.fails");
    assertThat(run.results.getSkippedTests()).isEmpty();
  }

  @Test(description = "GITHUB-3626")
  public void patternForTheOuterClassDoesNotMatchMethodsOfItsNestedClass() {
    Run run = new Run(XmlSuite.ParallelMode.NONE, OuterPatternSample.class);
    assertThat(names(run.results.getPassedTests()))
        .containsExactlyInAnyOrder("OuterPatternSample.prepare", "OuterPatternSample.run");
    assertThat(names(run.results.getFailedTests())).containsExactly("Nested.fails");
    assertThat(run.results.getSkippedTests()).isEmpty();
  }

  @Test(description = "GITHUB-3626")
  public void eachValueMatchesOnlyTheNestedClassThatItNames() {
    Run run = new Run(XmlSuite.ParallelMode.NONE, MixedValuesSample.class);
    assertThat(run.dependenciesOf("run"))
        .containsExactlyInAnyOrder("Nested.first", "MixedValuesSample.test_C1000001");
    assertThat(names(run.results.getPassedTests()))
        .containsExactlyInAnyOrder(
            "MixedValuesSample.test_C1000001",
            "MixedValuesSample.run",
            "Nested.first",
            "Nested.test_C2000002");
  }

  @Test(description = "GITHUB-3626")
  public void valueForATopLevelClassLeavesOutANestedSubclass() {
    Run run =
        new Run(XmlSuite.ParallelMode.NONE, TopLevelValueSample.class, TopLevelUpstream.class);
    assertThat(run.dependenciesOf("afterTopLevelUpstream"))
        .containsExactly("TopLevelUpstream.prepare");
    assertThat(names(run.results.getPassedTests()))
        .containsExactlyInAnyOrder(
            "TopLevelUpstream.prepare", "TopLevelValueSample.afterTopLevelUpstream");
    assertThat(names(run.results.getFailedTests())).containsExactly("FailingSubclass.prepare");
    assertThat(run.results.getSkippedTests()).isEmpty();
  }

  @Test(description = "GITHUB-3626")
  public void unqualifiedValueLeavesOutANestedClassThatInheritsTheMethod() {
    Run run = new Run(XmlSuite.ParallelMode.NONE, LocalValueSample.class);
    assertThat(run.dependenciesOf("afterOwnPrepare")).containsExactly("LocalValueSample.prepare");
    assertThat(names(run.results.getPassedTests()))
        .containsExactlyInAnyOrder("LocalValueSample.prepare", "LocalValueSample.afterOwnPrepare");
    assertThat(names(run.results.getFailedTests())).containsExactly("FailingSubclass.prepare");
    assertThat(run.results.getSkippedTests()).isEmpty();
  }

  @Test(description = "GITHUB-3626")
  public void unqualifiedValueNamesTheCopyInheritedFromANestedClass() {
    Run run =
        new Run(
            XmlSuite.ParallelMode.NONE, NestedBaseInheritingSample.class, NestedBaseOwner.class);
    assertThat(run.dependenciesOf("afterPrepare"))
        .containsExactly("NestedBaseInheritingSample.prepare");
    assertThat(names(run.results.getPassedTests()))
        .containsExactlyInAnyOrder(
            "NestedBaseInheritingSample.prepare", "NestedBaseInheritingSample.afterPrepare");
    assertThat(names(run.results.getFailedTests())).containsExactly("Base.prepare");
    assertThat(run.results.getSkippedTests()).isEmpty();
  }

  @Test(description = "GITHUB-3626")
  public void valueForANestedSuperclassNamesTheOverrideOnTheSubclass() {
    Run run =
        new Run(XmlSuite.ParallelMode.NONE, NestedBaseSubclassSample.class, NestedBaseOwner.class);
    assertThat(run.dependenciesOf("afterPrepare"))
        .containsExactly("NestedBaseSubclassSample.prepare");
    assertThat(names(run.results.getPassedTests()))
        .containsExactlyInAnyOrder(
            "NestedBaseSubclassSample.prepare", "NestedBaseSubclassSample.afterPrepare");
    assertThat(names(run.results.getFailedTests())).containsExactly("Base.prepare");
    assertThat(run.results.getSkippedTests()).isEmpty();
  }

  /**
   * The test method that depends on {@code Upstream.passes} runs after that method ends, and the
   * one that depends on {@code Upstream.fails} is skipped.
   */
  private static void assertWaitsForUpstream(Run run, String downstreamClass) {
    String afterPassingUpstream = downstreamClass + ".afterPassingUpstream";
    assertThat(names(run.results.getPassedTests()))
        .containsExactlyInAnyOrder("Upstream.passes", afterPassingUpstream);
    assertThat(names(run.results.getFailedTests())).containsExactly("Upstream.fails");
    assertThat(names(run.results.getSkippedTests()))
        .containsExactly(downstreamClass + ".afterFailingUpstream");
    assertThat(run.events)
        .containsSubsequence("end Upstream.passes", "start " + afterPassingUpstream);
  }

  /**
   * Runs the classes, and records the results and when each test method starts and ends. A test
   * method ends 50 ms after its body returns. A test method that did not wait for it would start in
   * that time, before the end.
   */
  private static final class Run implements IInvokedMethodListener, ITestListener {

    private final TestListenerAdapter results = new TestListenerAdapter();
    private final List<String> events = Collections.synchronizedList(new ArrayList<>());
    private final List<ITestNGMethod> allMethods = new ArrayList<>();

    private Run(XmlSuite.ParallelMode parallel, Class<?>... classes) {
      TestNG testng = create(classes);
      testng.setParallel(parallel);
      testng.setThreadCount(4);
      testng.addListener(results);
      testng.addListener(this);
      testng.run();
    }

    @Override
    public void onStart(ITestContext context) {
      allMethods.addAll(Arrays.asList(context.getAllTestMethods()));
    }

    @Override
    public void beforeInvocation(IInvokedMethod method, ITestResult testResult) {
      if (method.isTestMethod()) {
        events.add("start " + name(testResult));
      }
    }

    @Override
    public void afterInvocation(IInvokedMethod method, ITestResult testResult) {
      if (method.isTestMethod()) {
        try {
          Thread.sleep(50);
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
        }
        events.add("end " + name(testResult));
      }
    }

    /** The methods that decide whether the test method runs or is skipped. */
    private List<String> dependenciesOf(String methodName) {
      ITestNGMethod[] upstream =
          MethodHelper.findDependedUponMethods(
              method(methodName), allMethods.toArray(new ITestNGMethod[0]));
      return Arrays.stream(upstream).map(IssueTest::name).collect(Collectors.toList());
    }

    private ITestNGMethod method(String methodName) {
      return allMethods.stream()
          .filter(m -> m.getMethodName().equals(methodName))
          .findFirst()
          .orElseThrow(AssertionError::new);
    }
  }

  private static List<String> names(Collection<ITestResult> results) {
    return results.stream().map(IssueTest::name).collect(Collectors.toList());
  }

  private static String name(ITestResult result) {
    return name(result.getMethod());
  }

  private static String name(ITestNGMethod method) {
    return method.getTestClass().getRealClass().getSimpleName() + "." + method.getMethodName();
  }
}
