package org.testng.dependent.samples.pattern;

import org.testng.annotations.Test;

/**
 * The value names setup of OtherSetupSample. It must not name setup, which the class inherits and
 * which depends on run.
 */
public class DependsOnOtherClassSample extends SetupAfterRunBase {

  @Test(dependsOnMethods = "org.testng.dependent.samples.pattern.OtherSetupSample.setup")
  public void run() {}
}
