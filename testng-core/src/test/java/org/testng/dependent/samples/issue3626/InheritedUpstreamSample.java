package org.testng.dependent.samples.issue3626;

import org.testng.annotations.Test;

/** The nested class inherits its test methods. The values name the nested class. */
public class InheritedUpstreamSample {

  @Test(
      dependsOnMethods =
          "org.testng.dependent.samples.issue3626.InheritedUpstreamSample$Upstream.passes")
  public void afterPassingUpstream() {}

  @Test(
      dependsOnMethods =
          "org.testng.dependent.samples.issue3626.InheritedUpstreamSample$Upstream.fails")
  public void afterFailingUpstream() {}

  public static class Upstream extends UpstreamBase {}
}
