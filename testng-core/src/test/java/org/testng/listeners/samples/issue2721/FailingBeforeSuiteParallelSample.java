package org.testng.listeners.samples.issue2721;

import static org.testng.Assert.fail;

import org.testng.annotations.BeforeSuite;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

public class FailingBeforeSuiteParallelSample {

  @BeforeSuite
  public void beforeSuite() {
    fail("The @BeforeSuite method fails");
  }

  @DataProvider(name = "dp", parallel = true)
  public Object[][] dp() {
    return new Object[][] {{"P1"}, {"P2"}};
  }

  @Test(dataProvider = "dp")
  public void listenerSkipsThisOne(String value) {}

  @Test(dataProvider = "dp")
  public void listenerLetsThisOneRun(String value) {}
}
