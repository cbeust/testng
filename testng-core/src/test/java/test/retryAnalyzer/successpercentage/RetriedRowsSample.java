package test.retryAnalyzer.successpercentage;

import org.testng.IRetryAnalyzer;
import org.testng.ITestResult;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

public class RetriedRowsSample {

  /**
   * Retries the first two rows once in each invocation: each row has an analyzer of its own, which
   * agrees and refuses in turn. Never retries the last row.
   */
  public static class RetryFirstTwoRows implements IRetryAnalyzer {
    private boolean retried;

    @Override
    public boolean retry(ITestResult result) {
      if ("never retried".equals(result.getParameters()[0])) {
        return false;
      }
      retried = !retried;
      return retried;
    }
  }

  @DataProvider
  public Object[][] rows() {
    return new Object[][] {{"retried first"}, {"retried second"}, {"never retried"}};
  }

  @Test(
      dataProvider = "rows",
      invocationCount = 3,
      successPercentage = 50,
      retryAnalyzer = RetryFirstTwoRows.class)
  public void everyAttemptFails(String row) {
    throw new AssertionError("fails");
  }
}
