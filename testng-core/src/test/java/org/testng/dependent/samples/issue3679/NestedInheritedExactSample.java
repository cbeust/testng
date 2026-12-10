package org.testng.dependent.samples.issue3679;

import org.testng.annotations.Test;

/**
 * The {@code dependsOnMethods} value of {@code main} names one inherited method of the nested class
 * {@code Upstream} (GITHUB-3679).
 */
public class NestedInheritedExactSample {

  public static class Upstream extends InheritedUpstreamBase {}

  @Test(
      groups = "g",
      dependsOnMethods =
          "org.testng.dependent.samples.issue3679.NestedInheritedExactSample$Upstream.prepOne")
  public void main() {}
}
