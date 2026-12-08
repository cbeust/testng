package org.testng.inheritance.samples.issue3674;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;

public interface MidConfiguration extends BaseConfiguration {
  @BeforeMethod
  default void beforeMidConfiguration() {}

  @AfterMethod
  default void afterMidConfiguration() {}
}
