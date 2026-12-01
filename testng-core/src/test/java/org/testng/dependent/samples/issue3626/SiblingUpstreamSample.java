package org.testng.dependent.samples.issue3626;

import static org.assertj.core.api.Assertions.fail;

import org.testng.annotations.Test;

/** A static nested class depends on a sibling static nested class. */
public class SiblingUpstreamSample {

  public static class Upstream {

    @Test
    public void passes() {}

    @Test
    public void fails() {
      fail("Upstream.fails failed on purpose");
    }
  }

  public static class Downstream {

    @Test(
        dependsOnMethods =
            "org.testng.dependent.samples.issue3626.SiblingUpstreamSample$Upstream.passes")
    public void afterPassingUpstream() {}

    @Test(
        dependsOnMethods =
            "org.testng.dependent.samples.issue3626.SiblingUpstreamSample$Upstream.fails")
    public void afterFailingUpstream() {}
  }
}
