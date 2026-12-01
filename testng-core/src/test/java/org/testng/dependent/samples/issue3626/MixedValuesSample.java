package org.testng.dependent.samples.issue3626;

import org.testng.annotations.Test;

/**
 * The first value names the nested class. The second value is a pattern without a class name, so it
 * matches methods of the outer class only (GITHUB-141).
 */
public class MixedValuesSample {

  @Test
  public void test_C1000001() {}

  @Test(
      dependsOnMethods = {
        "org.testng.dependent.samples.issue3626.MixedValuesSample$Nested.first",
        "test_C[0-9]{7}"
      })
  public void run() {}

  public static class Nested {

    @Test
    public void first() {}

    @Test
    public void test_C2000002() {}
  }
}
