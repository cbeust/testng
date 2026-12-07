package org.testng.inheritance.samples.issue3674;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

public class ConfiguredSubclass extends ConfiguredClass {
  @BeforeMethod
  public void beforeConfiguredSubclass() {}

  @AfterMethod
  public void afterConfiguredSubclass() {}

  @Test
  public void testConfiguredSubclass() {}
}
