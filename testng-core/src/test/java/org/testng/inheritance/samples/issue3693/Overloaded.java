package org.testng.inheritance.samples.issue3693;

import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

public class Overloaded extends OverloadedBase implements OverloadedInterface {
  @BeforeMethod
  public void beforeOverloaded() {}

  @Test
  public void testOverloaded() {}
}
