package org.testng.invocationcount;

import static org.assertj.core.api.Assertions.assertThat;

import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.invocationcount.samples.TimedInvocationsSample;
import test.SimpleBaseTest;

public class TimedInvocationCountTest extends SimpleBaseTest {

  @DataProvider
  public Object[][] samples() {
    return new Object[][] {
      {TimedInvocationsSample.WithoutTimeOut.class},
      {TimedInvocationsSample.WithTimeOut.class},
      {TimedInvocationsSample.WithInvocationTimeOut.class},
      {TimedInvocationsSample.WithTimeOutOnAThreadPool.class}
    };
  }

  /**
   * Each of the four invocations counts once, with or without a {@code timeOut} or an {@code
   * invocationTimeOut}. Without a thread pool, the invocations of a method with an {@code
   * invocationTimeOut} run in one timed call that gives one result.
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
}
