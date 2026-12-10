package org.testng.inheritance.samples.issue3693;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;

public interface MixedInterface {
  @BeforeMethod
  default void beforeMixedInterface() {}

  @AfterMethod
  default void afterMixedInterface() {}
}
