package org.testng.dependent.samples.issue2840;

import org.testng.annotations.Test;

public class AfterRecoveredRowSample {

  @Test(dependsOnMethods = "org.testng.dependent.samples.issue2840.RecoveredRowSample.row")
  public void after() {}
}
