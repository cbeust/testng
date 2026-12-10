package org.testng.inheritance.samples.issue3693;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;

public interface LeftConfiguration extends TopConfiguration {
  @BeforeMethod
  default void beforeLeftConfiguration() {}

  @AfterMethod
  default void afterLeftConfiguration() {}
}
