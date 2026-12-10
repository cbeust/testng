package org.testng.inheritance.samples.issue3693;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;

public interface RightConfiguration extends TopConfiguration {
  @BeforeMethod
  default void beforeRightConfiguration() {}

  @AfterMethod
  default void afterRightConfiguration() {}
}
