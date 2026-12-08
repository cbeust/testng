package org.testng.inheritance.samples.issue3674;

import org.testng.annotations.AfterTest;
import org.testng.annotations.BeforeTest;
import org.testng.annotations.Test;

public class SecondSibling extends SiblingBase {
  @BeforeTest
  public void beforeSecondSibling() {}

  @AfterTest
  public void afterSecondSibling() {}

  @Test
  public void testSecondSibling() {}
}
