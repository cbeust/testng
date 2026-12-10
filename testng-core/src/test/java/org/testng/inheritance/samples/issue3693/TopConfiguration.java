package org.testng.inheritance.samples.issue3693;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;

public interface TopConfiguration {
  @BeforeMethod
  default void beforeTopConfiguration() {}

  @AfterMethod
  default void afterTopConfiguration() {}
}
