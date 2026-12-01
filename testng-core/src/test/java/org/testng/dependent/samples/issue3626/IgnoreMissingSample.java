package org.testng.dependent.samples.issue3626;

import static org.assertj.core.api.Assertions.fail;

import org.testng.annotations.Test;

/**
 * With {@code ignoreMissingDependencies}, a value that matches no method is left out. This value
 * matches the method of the nested class, so it stays.
 */
public class IgnoreMissingSample {

  @Test(
      dependsOnMethods =
          "org.testng.dependent.samples.issue3626.IgnoreMissingSample$Upstream.fails",
      ignoreMissingDependencies = true)
  public void afterFailingUpstream() {}

  public static class Upstream {

    @Test
    public void fails() {
      fail("Upstream.fails failed on purpose");
    }
  }
}
