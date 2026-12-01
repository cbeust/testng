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
import org.testng.dependent.samples.issue3626.IgnoreMissingSample;
import org.testng.dependent.samples.issue3626.InheritedUpstreamSample;
import org.testng.dependent.samples.issue3626.MixedValuesSample;
import org.testng.dependent.samples.issue3626.NestedUpstreamSample;
import org.testng.dependent.samples.issue3626.OuterPatternSample;
import org.testng.dependent.samples.issue3626.SiblingUpstreamSample;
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
    Run run = new Run(parallel, NestedUpstreamSample.class);
    assertThat(names(run.results.getPassedTests()))
        .containsExactlyInAnyOrder("Upstream.passes", "NestedUpstreamSample.afterPassingUpstream");
    assertThat(names(run.results.getFailedTests())).containsExactly("Upstream.fails");
    assertThat(names(run.results.getSkippedTests()))
        .containsExactly("NestedUpstreamSample.afterFailingUpstream");
    assertThat(run.started)
        .containsSubsequence("Upstream.passes", "NestedUpstreamSample.afterPassingUpstream");
  }

  @Test(description = "GITHUB-3626", dataProvider = "parallelModes")
  public void nestedClassDependsOnAMethodOfASiblingNestedClass(XmlSuite.ParallelMode parallel) {
    Run run = new Run(parallel, SiblingUpstreamSample.class);
    assertThat(names(run.results.getPassedTests()))
        .containsExactlyInAnyOrder("Upstream.passes", "Downstream.afterPassingUpstream");
    assertThat(names(run.results.getFailedTests())).containsExactly("Upstream.fails");
    assertThat(names(run.results.getSkippedTests()))
        .containsExactly("Downstream.afterFailingUpstream");
    assertThat(run.started)
        .containsSubsequence("Upstream.passes", "Downstream.afterPassingUpstream");
  }

  @Test(description = "GITHUB-3626")
  public void valueNamesTheClassThatDeclaresAMethodThatANestedClassInherits() {
    Run run = new Run(XmlSuite.ParallelMode.NONE, InheritedUpstreamSample.class);
    assertThat(run.results.getPassedTests()).isEmpty();
    assertThat(names(run.results.getFailedTests())).containsExactly("Upstream.prepare");
    assertThat(names(run.results.getSkippedTests()))
        .containsExactly("InheritedUpstreamSample.afterFailingUpstream");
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
    ITestNGMethod dependant =
        run.allMethods.stream()
            .filter(m -> m.getMethodName().equals("run"))
            .findFirst()
            .orElseThrow(AssertionError::new);
    ITestNGMethod[] upstream =
        MethodHelper.findDependedUponMethods(
            dependant, run.allMethods.toArray(new ITestNGMethod[0]));
    assertThat(Arrays.stream(upstream).map(IssueTest::name))
        .containsExactlyInAnyOrder("Nested.first", "MixedValuesSample.test_C1000001");
    assertThat(names(run.results.getPassedTests()))
        .containsExactlyInAnyOrder(
            "MixedValuesSample.test_C1000001",
            "MixedValuesSample.run",
            "Nested.first",
            "Nested.test_C2000002");
  }

  /** Runs the classes and records the results and the start order of the test methods. */
  private static final class Run implements IInvokedMethodListener, ITestListener {

    private final TestListenerAdapter results = new TestListenerAdapter();
    private final List<String> started = Collections.synchronizedList(new ArrayList<>());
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
        started.add(name(testResult));
      }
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
