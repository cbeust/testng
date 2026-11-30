package org.testng.dependent.samples.issue2840;

import org.testng.annotations.Test;

public class AfterTerminalRowSample {

  @Test(dependsOnMethods = "org.testng.dependent.samples.issue2840.TerminalRowSample.row")
  public void after() {}
}
