package org.testng.inheritance.samples.issue3693;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;

public class MixedBase {
  @BeforeMethod
  public void beforeMixedBase() {}

  @AfterMethod
  public void afterMixedBase() {}
}
