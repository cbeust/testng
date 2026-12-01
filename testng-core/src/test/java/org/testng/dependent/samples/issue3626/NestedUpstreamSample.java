package org.testng.dependent.samples.issue3626;

import static org.assertj.core.api.Assertions.fail;

import org.testng.annotations.Test;

/** The nested-class case of GITHUB-2840: the outer class depends on its static nested class. */
public class NestedUpstreamSample {

  @Test(
      dependsOnMethods =
          "org.testng.dependent.samples.issue3626.NestedUpstreamSample$Upstream.passes")
  public void afterPassingUpstream() {}

  @Test(
      dependsOnMethods =
          "org.testng.dependent.samples.issue3626.NestedUpstreamSample$Upstream.fails")
  public void afterFailingUpstream() {}

  public static class Upstream {

    @Test
    public void passes() {}

    @Test
    public void fails() {
      fail("Upstream.fails failed on purpose");
    }
  }
}
