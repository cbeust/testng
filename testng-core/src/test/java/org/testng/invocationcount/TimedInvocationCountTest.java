package org.testng.invocationcount;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Objects;
import java.util.concurrent.TimeUnit;
import org.testng.ITestResult;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.internal.thread.ThreadTimeoutException;
import org.testng.invocationcount.samples.StoppedTimedInvocationsSample;
import org.testng.invocationcount.samples.TimedInvocationsSample;
import test.SimpleBaseTest;

public class TimedInvocationCountTest extends SimpleBaseTest {

  @DataProvider
  public Object[][] samples() {
    return new Object[][] {
      {TimedInvocationsSample.WithoutTimeOut.class},
      {TimedInvocationsSample.WithTimeOut.class},
      {TimedInvocationsSample.WithInvocationTimeOut.class},
      {TimedInvocationsSample.WithTimeOutOnAThreadPool.class},
      {TimedInvocationsSample.WithInvocationTimeOutOnAThreadPool.class}
    };
  }

  /**
   * Each of the four invocations counts once, with or without a {@code timeOut} or an {@code
   * invocationTimeOut}, and with or without a thread pool. Without a thread pool, the invocations
   * of a method with an {@code invocationTimeOut} run in one timed call that gives one result.
   */
  @Test(dataProvider = "samples")
  public void eachInvocationCountsOnce(Class<?> sample) {
    TestNG testng = create(sample);
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);
    testng.run();

    assertThat(listener.getFailedTests()).isEmpty();
    assertThat(listener.getPassedTests())
        .isNotEmpty()
        .allSatisfy(
            result -> assertThat(result.getMethod().getCurrentInvocationCount()).isEqualTo(4));
  }

  /**
   * A failure stops the invocations of a method with an {@code invocationTimeOut}. The call still
   * counts as all the invocations, so the {@code lastTimeOnly} configuration method runs.
   */
  @Test
  public void aFailureStopsTheInvocationsAndTheyAllCount() {
    StoppedTimedInvocationsSample.reset();

    ITestResult result = runOne(StoppedTimedInvocationsSample.FailsOnTheSecondInvocation.class);

    assertThat(result.getStatus()).isEqualTo(ITestResult.FAILURE);
    assertThat(result.getThrowable()).isInstanceOf(IllegalStateException.class);
    assertThat(result.getMethod().getCurrentInvocationCount()).isEqualTo(3);
    assertThat(StoppedTimedInvocationsSample.CALLS)
        .containsExactly("beforeMethod", "f", "f", "afterMethod");
  }

  /**
   * The time-out stops the invocations of a method with an {@code invocationTimeOut}, and the call
   * counts as all of them. The invocation that ignores the interrupt ends after the run, and it
   * does not change the count or start another invocation.
   */
  @Test
  public void theTimeOutStopsTheInvocationsAndALateEndChangesNothing() throws InterruptedException {
    StoppedTimedInvocationsSample.reset();

    ITestResult result = runOne(StoppedTimedInvocationsSample.TimedOut.class);

    assertThat(result.getStatus()).isEqualTo(ITestResult.FAILURE);
    assertThat(result.getThrowable()).isInstanceOf(ThreadTimeoutException.class);
    assertThat(result.getMethod().getCurrentInvocationCount()).isEqualTo(3);
    assertThat(StoppedTimedInvocationsSample.CALLS)
        .containsExactly("beforeMethod", "f", "f", "afterMethod");

    Thread worker =
        Objects.requireNonNull(StoppedTimedInvocationsSample.worker, "no second invocation");
    StoppedTimedInvocationsSample.release.countDown();
    // The thread ends after the call, so no invocation can start after the join.
    worker.join(TimeUnit.SECONDS.toMillis(10));
    assertThat(worker.isAlive()).isFalse();

    assertThat(result.getMethod().getCurrentInvocationCount()).isEqualTo(3);
    assertThat(StoppedTimedInvocationsSample.CALLS)
        .containsExactly("beforeMethod", "f", "f", "afterMethod");
  }

  private static ITestResult runOne(Class<?> sample) {
    TestNG testng = create(sample);
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);
    testng.run();

    assertThat(listener.getPassedTests()).isEmpty();
    assertThat(listener.getFailedTests()).hasSize(1);
    return listener.getFailedTests().get(0);
  }
}
