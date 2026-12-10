package org.testng.listeners.samples.issue2721;

import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

public class DataDrivenTestsSample {

  @DataProvider(name = "dp")
  public Object[][] dp() {
    return new Object[][] {{"P1"}, {"P2"}};
  }

  @Test(dataProvider = "dp")
  public void listenerSkipsThisOne(String value) {}

  @Test(dataProvider = "dp")
  public void listenerLetsThisOneRun(String value) {}
}
