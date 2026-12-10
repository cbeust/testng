package org.testng.dependent.samples.issue3679;

import org.testng.annotations.Test;

/**
 * The {@code dependsOnMethods} value of {@code main} is a regular expression that names inherited
 * methods of the nested class {@code Upstream} (GITHUB-3679).
 */
public class NestedInheritedRegexSample {

  public static class Upstream extends InheritedUpstreamBase {}

  @Test(
      groups = "g",
      dependsOnMethods =
          "org.testng.dependent.samples.issue3679.NestedInheritedRegexSample$Upstream.prep.*")
  public void main() {}
}
