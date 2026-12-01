package org.testng.dependent.samples.issue3626;

import static org.assertj.core.api.Assertions.fail;

import org.testng.annotations.Test;

/**
 * The pattern names the outer class only. It must not match the methods of the nested class
 * (GITHUB-141).
 */
public class OuterPatternSample {

  @Test
  public void prepare() {}

  @Test(dependsOnMethods = "org.testng.dependent.samples.issue3626.OuterPatternSample.*")
  public void run() {}

  public static class Nested {

    @Test
    public void fails() {
      fail("Nested.fails failed on purpose");
    }
  }
}
