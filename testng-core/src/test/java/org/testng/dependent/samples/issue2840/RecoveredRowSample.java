package org.testng.dependent.samples.issue2840;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.testng.Assert;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

/** Row 0 passes. Row 1 fails once and passes when it is retried. */
public class RecoveredRowSample {

  private final Set<Integer> failedOnce = ConcurrentHashMap.newKeySet();

  @DataProvider
  public static Object[][] rows() {
    return new Object[][] {{0}, {1}};
  }

  @Test(dataProvider = "rows", retryAnalyzer = RetryOnce.class)
  public void row(int row) {
    if (row == 1 && failedOnce.add(row)) {
      Assert.fail("row 1 first attempt");
    }
  }

  @Test(dependsOnMethods = "row")
  public void afterRowInSameClass() {}
}
