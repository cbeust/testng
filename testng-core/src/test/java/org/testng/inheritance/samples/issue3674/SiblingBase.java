package org.testng.inheritance.samples.issue3674;

import org.testng.annotations.AfterTest;
import org.testng.annotations.BeforeTest;

public class SiblingBase {
  @BeforeTest
  public void beforeSiblingBase() {}

  @AfterTest
  public void afterSiblingBase() {}
}
