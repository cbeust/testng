package org.testng.inheritance.samples.issue3674;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.Test;

public class AfterLeaf extends AfterMid {
  @AfterMethod
  public void afterLeaf01() {}

  @AfterMethod
  public void afterLeaf02() {}

  @AfterMethod
  public void afterLeaf03() {}

  @AfterMethod
  public void afterLeaf04() {}

  @AfterMethod
  public void afterLeaf05() {}

  @AfterMethod
  public void afterLeaf06() {}

  @AfterMethod
  public void afterLeaf07() {}

  @AfterMethod
  public void afterLeaf08() {}

  @AfterMethod
  public void afterLeaf09() {}

  @AfterMethod
  public void afterLeaf10() {}

  @AfterMethod
  public void afterLeaf11() {}

  @AfterMethod
  public void afterLeaf12() {}

  @Test
  public void test() {}
}
