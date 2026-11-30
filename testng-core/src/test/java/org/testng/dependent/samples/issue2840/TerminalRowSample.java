package org.testng.dependent.samples.issue2840;

import org.testng.Assert;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

/** Row 0 passes. Row 1 fails, and fails again when it is retried. */
public class TerminalRowSample {

  @DataProvider
  public static Object[][] rows() {
    return new Object[][] {{0}, {1}};
  }

  @Test(dataProvider = "rows", retryAnalyzer = RetryOnce.class)
  public void row(int row) {
    if (row == 1) {
      Assert.fail("row 1 failure");
    }
  }

  @Test(dependsOnMethods = "row")
  public void afterRowInSameClass() {}
}
