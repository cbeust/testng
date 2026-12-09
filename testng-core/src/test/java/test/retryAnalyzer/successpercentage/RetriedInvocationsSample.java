package test.retryAnalyzer.successpercentage;

import org.testng.IRetryAnalyzer;
import org.testng.ITestResult;
import org.testng.annotations.Test;

public class RetriedInvocationsSample {

  /**
   * Retries each invocation once. The analyzer is shared by the invocations of a method, so it
   * agrees and refuses in turn.
   */
  public static class RetryEachInvocationOnce implements IRetryAnalyzer {
    private boolean retried;

    @Override
    public boolean retry(ITestResult result) {
      retried = !retried;
      return retried;
    }
  }

  @Test(invocationCount = 2, successPercentage = 50, retryAnalyzer = RetryEachInvocationOnce.class)
  public void twoInvocations() {
    throw new AssertionError("fails");
  }

  @Test(invocationCount = 4, successPercentage = 50, retryAnalyzer = RetryEachInvocationOnce.class)
  public void fourInvocations() {
    throw new AssertionError("fails");
  }
}
