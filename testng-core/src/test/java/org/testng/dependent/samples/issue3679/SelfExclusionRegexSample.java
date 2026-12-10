package org.testng.dependent.samples.issue3679;

import org.testng.annotations.Test;

/**
 * The {@code dependsOnMethods} value of {@code main} matches only {@code main} itself in the first
 * stage, which compares it with the name of the class that declares each method. Because candidate
 * matching excludes {@code main}, the test-class fallback names {@code mainHelper}, which the class
 * inherits, instead (GITHUB-3679). {@code helper} does not match {@code main.*}, so it is not
 * named.
 */
public class SelfExclusionRegexSample extends SelfExclusionRegexBase {

  @Test
  public void helper() {}

  @Test(
      groups = "g",
      dependsOnMethods = "org.testng.dependent.samples.issue3679.SelfExclusionRegexSample.main.*")
  public void main() {}
}
