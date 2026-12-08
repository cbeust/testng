package org.testng.inheritance.samples.issue3674;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;

public interface BaseConfiguration {
  @BeforeMethod
  default void beforeBaseConfiguration() {}

  @AfterMethod
  default void afterBaseConfiguration() {}
}
