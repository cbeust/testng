package org.testng.dependent.samples.issue3626;

import static org.assertj.core.api.Assertions.fail;

import org.testng.annotations.Test;

/**
 * With {@code ignoreMissingDependencies}, a value that matches no method is left out: a method that
 * the nested class does not have, or a nested class that does not exist.
 */
public class MissingUpstreamSample {

  @Test(
      dependsOnMethods =
          "org.testng.dependent.samples.issue3626.MissingUpstreamSample$Upstream.missing",
      ignoreMissingDependencies = true)
  public void afterMissingMethod() {}

  @Test(
      dependsOnMethods =
          "org.testng.dependent.samples.issue3626.MissingUpstreamSample$Missing.fails",
      ignoreMissingDependencies = true)
  public void afterMissingClass() {}

  public static class Upstream {

    @Test
    public void fails() {
      fail("Upstream.fails failed on purpose");
    }
  }
}
