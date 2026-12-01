package org.testng.dependent.samples.issue3626;

import org.testng.annotations.Test;

/**
 * The nested class inherits its test method, so the value names the class that declares that
 * method, as for a top-level class.
 */
public class InheritedUpstreamSample {

  @Test(dependsOnMethods = "org.testng.dependent.samples.issue3626.UpstreamBase.prepare")
  public void afterFailingUpstream() {}

  public static class Upstream extends UpstreamBase {}
}
