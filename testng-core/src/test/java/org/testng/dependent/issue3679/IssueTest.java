package org.testng.dependent.issue3679;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import org.testng.IInvokedMethod;
import org.testng.IInvokedMethodListener;
import org.testng.ITestResult;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.annotations.Test;
import org.testng.dependent.samples.issue3679.RegexDependsOnSample;
import test.SimpleBaseTest;

/**
 * GITHUB-3679. A {@code dependsOnMethods} value that is a regular expression names its methods when
 * a group filter is active, the way a plain method name does: the matched methods join the run,
 * before the method that depends on them.
 */
public class IssueTest extends SimpleBaseTest {

  @Test(description = "GITHUB-3679")
  public void regexDependencyNamesItsMethodsWithAGroupFilter() {
    assertRegexDependencyRan(new Run("g"));
  }

  @Test(description = "GITHUB-3679")
  public void regexDependencyNamesItsMethodsWithoutAGroupFilter() {
    assertRegexDependencyRan(new Run(null));
  }

  private static void assertRegexDependencyRan(Run run) {
    assertThat(names(run.results.getPassedTests()))
        .containsExactlyInAnyOrder(
            "RegexDependsOnSample.prepOne",
            "RegexDependsOnSample.prepTwo",
            "RegexDependsOnSample.main");
    assertThat(run.results.getFailedTests()).isEmpty();
    assertThat(run.results.getSkippedTests()).isEmpty();
    assertThat(run.events)
        .containsSubsequence(
            "start RegexDependsOnSample.prepOne", "start RegexDependsOnSample.main")
        .containsSubsequence(
            "start RegexDependsOnSample.prepTwo", "start RegexDependsOnSample.main");
  }

  /** Runs {@link RegexDependsOnSample}, filtered to the given group when one is given. */
  private static final class Run implements IInvokedMethodListener {

    private final TestListenerAdapter results = new TestListenerAdapter();
    private final List<String> events = Collections.synchronizedList(new ArrayList<>());

    private Run(String includedGroup) {
      TestNG testng = create(RegexDependsOnSample.class);
      if (includedGroup != null) {
        testng.setGroups(includedGroup);
      }
      testng.addListener(results);
      testng.addListener(this);
      testng.run();
    }

    @Override
    public void beforeInvocation(IInvokedMethod method, ITestResult testResult) {
      if (method.isTestMethod()) {
        events.add("start " + name(testResult));
      }
    }
  }

  private static List<String> names(Collection<ITestResult> results) {
    return results.stream().map(IssueTest::name).collect(Collectors.toList());
  }

  private static String name(ITestResult result) {
    return result.getMethod().getTestClass().getRealClass().getSimpleName()
        + "."
        + result.getMethod().getMethodName();
  }
}
