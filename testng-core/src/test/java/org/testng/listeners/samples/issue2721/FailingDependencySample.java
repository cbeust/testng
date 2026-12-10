package org.testng.listeners.samples.issue2721;

import static org.testng.Assert.fail;

import org.testng.annotations.Test;

public class FailingDependencySample {

  @Test
  public void fails() {
    fail("The test that the others depend on fails");
  }

  @Test(dependsOnMethods = "fails")
  public void listenerSkipsThisOne() {}

  @Test(dependsOnMethods = "fails")
  public void listenerLetsThisOneRun() {}
}
