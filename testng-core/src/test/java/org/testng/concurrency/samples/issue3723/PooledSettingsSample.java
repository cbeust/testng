package org.testng.concurrency.samples.issue3723;

import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

public class PooledSettingsSample {

  @Test(
      threadPoolSize = 2,
      invocationCount = 2,
      invocationTimeOut = 10_000,
      ignoreMissingDependencies = true,
      dataProvider = "dp")
  public void pooled(int i) {}

  @Test(
      invocationCount = 2,
      invocationTimeOut = 10_000,
      ignoreMissingDependencies = true,
      dataProvider = "dp")
  public void notPooled(int i) {}

  @DataProvider
  public Object[][] dp() {
    return new Object[][] {{1}};
  }
}
