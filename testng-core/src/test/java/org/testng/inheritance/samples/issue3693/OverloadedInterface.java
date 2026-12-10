package org.testng.inheritance.samples.issue3693;

import org.testng.annotations.BeforeMethod;

public interface OverloadedInterface {
  @BeforeMethod
  default void beforeOverloadedInterface() {}
}
