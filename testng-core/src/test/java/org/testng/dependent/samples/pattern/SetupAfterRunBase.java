package org.testng.dependent.samples.pattern;

import org.testng.annotations.Test;

public class SetupAfterRunBase {

  @Test(dependsOnMethods = "run")
  public void setup() {}
}
