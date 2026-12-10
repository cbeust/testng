package org.testng.inheritance.samples.issue3693;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

public class Mixed extends MixedBase implements MixedInterface {
  @BeforeMethod
  public void beforeMixed() {}

  @AfterMethod
  public void afterMixed() {}

  @Test
  public void testMixed() {}
}
