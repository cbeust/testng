package org.testng.inheritance.samples.issue3693;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

public class Diamond implements LeftConfiguration, RightConfiguration {
  @BeforeMethod
  public void beforeDiamond() {}

  @AfterMethod
  public void afterDiamond() {}

  @Test
  public void testDiamond() {}
}
