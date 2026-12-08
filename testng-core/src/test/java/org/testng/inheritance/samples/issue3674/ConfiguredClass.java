package org.testng.inheritance.samples.issue3674;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;

public class ConfiguredClass implements MidConfiguration {
  @BeforeMethod
  public void beforeConfiguredClass() {}

  @AfterMethod
  public void afterConfiguredClass() {}
}
