package org.testng.listeners.issue2721;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import org.testng.ITestResult;
import org.testng.SkipException;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.listeners.samples.issue2721.DataDrivenTestsSample;
import org.testng.listeners.samples.issue2721.FailingBeforeSuiteParallelSample;
import org.testng.listeners.samples.issue2721.FailingBeforeSuiteSample;
import org.testng.listeners.samples.issue2721.FailingDependencySample;
import org.testng.listeners.samples.issue2721.SkippingListener;
import test.SimpleBaseTest;

/**
 * GITHUB-2721: a listener that throws a {@link SkipException} from {@code onTestStart}, for a test
 * that TestNG skips anyway. TestNG announces each invocation that will not run with {@code
 * onTestStart}, so the listener sees these tests too.
 */
public class IssueTest extends SimpleBaseTest {

  @Test(description = "GITHUB-2721", dataProvider = "failingBeforeSuite")
  public void aTestThatAConfigurationFailureSkipsStaysSkippedWithItsParameters(Class<?> sample) {
    SkippingListener listener = new SkippingListener();
    TestListenerAdapter results = run(sample, listener);

    assertThat(listener.started())
        .containsExactlyInAnyOrder(
            "listenerSkipsThisOne",
            "listenerSkipsThisOne",
            "listenerLetsThisOneRun",
            "listenerLetsThisOneRun");
    assertThat(names(results.getPassedTests())).isEmpty();
    assertThat(names(results.getFailedTests())).isEmpty();
    assertThat(names(results.getSkippedTests()))
        .containsExactlyInAnyOrder(
            "listenerSkipsThisOne(P1)",
            "listenerSkipsThisOne(P2)",
            "listenerLetsThisOneRun(P1)",
            "listenerLetsThisOneRun(P2)");
    // Each one carries the failure that skipped it, not the skip of the listener.
    assertThat(results.getSkippedTests())
        .allSatisfy(
            result ->
                assertThat(result.getThrowable())
                    .isInstanceOf(AssertionError.class)
                    .hasMessage("The @BeforeSuite method fails"));
  }

  @DataProvider(name = "failingBeforeSuite")
  public Object[][] failingBeforeSuite() {
    return new Object[][] {
      {FailingBeforeSuiteSample.class}, {FailingBeforeSuiteParallelSample.class}
    };
  }

  @Test(description = "GITHUB-2721")
  public void aTestThatAFailedDependencySkipsStaysSkipped() {
    SkippingListener listener = new SkippingListener();
    TestListenerAdapter results = run(FailingDependencySample.class, listener);

    assertThat(names(results.getPassedTests())).isEmpty();
    assertThat(names(results.getFailedTests())).containsExactly("fails()");
    assertThat(names(results.getSkippedTests()))
        .containsExactlyInAnyOrder("listenerSkipsThisOne()", "listenerLetsThisOneRun()");
    assertThat(results.getSkippedTests())
        .allSatisfy(result -> assertThat(result.getThrowable()).hasMessageContaining("depends on"));
  }

  @Test(description = "GITHUB-2721")
  public void withoutAConfigurationFailureTheListenerSkipsTheTestWithItsParameters() {
    SkippingListener listener = new SkippingListener();
    TestListenerAdapter results = run(DataDrivenTestsSample.class, listener);

    assertThat(names(results.getFailedTests())).isEmpty();
    assertThat(names(results.getPassedTests()))
        .containsExactlyInAnyOrder("listenerLetsThisOneRun(P1)", "listenerLetsThisOneRun(P2)");
    assertThat(names(results.getSkippedTests()))
        .containsExactlyInAnyOrder("listenerSkipsThisOne(P1)", "listenerSkipsThisOne(P2)");
    assertThat(results.getSkippedTests())
        .allSatisfy(
            result ->
                assertThat(result.getThrowable())
                    .isInstanceOf(SkipException.class)
                    .hasMessage("Skipped by the listener"));
  }

  private static TestListenerAdapter run(Class<?> sample, SkippingListener listener) {
    TestNG testng = create(sample);
    TestListenerAdapter results = new TestListenerAdapter();
    testng.addListener(listener);
    testng.addListener(results);
    // A SkipException that leaves the run would skip this test instead of failing it.
    assertThatCode(testng::run).doesNotThrowAnyException();
    return results;
  }

  private static List<String> names(List<ITestResult> results) {
    return results.stream()
        .map(
            result ->
                result.getName()
                    + Arrays.stream(result.getParameters())
                        .map(String::valueOf)
                        .collect(Collectors.joining(", ", "(", ")")))
        .collect(Collectors.toList());
  }
}
