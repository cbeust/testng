package org.testng.dependent.samples.issue3679;

import org.testng.annotations.Test;

/**
 * The {@code dependsOnMethods} value of {@code main} matches only {@code main} itself in the first
 * stage. Because candidate matching excludes {@code main}, the test-class fallback matches {@code
 * helper} instead (GITHUB-3679).
 */
public class SelfExclusionRegexSample {

  @Test
  public void helper() {}

  @Test(
      groups = "g",
      dependsOnMethods = "org.testng.dependent.samples.issue3679.SelfExclusionRegexSample.main.*")
  public void main() {}
}
