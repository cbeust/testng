package org.testng.inheritance.samples.issue3674;

import org.testng.annotations.AfterTest;
import org.testng.annotations.BeforeTest;
import org.testng.annotations.Test;

public class FirstSibling extends SiblingBase {
  @BeforeTest
  public void beforeFirstSibling() {}

  @AfterTest
  public void afterFirstSibling() {}

  @Test
  public void testFirstSibling() {}
}
