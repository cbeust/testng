package org.testng.dependent.samples.issue3679;

import org.testng.annotations.Test;

/**
 * Multi-step dependency chain mixing regular expressions and an exact method name (GITHUB-3679).
 */
public class TransitiveRegexSample {

  @Test
  public void stepA1() {}

  @Test
  public void stepA2() {}

  @Test(dependsOnMethods = "stepA[0-9]+")
  public void stepB1() {}

  @Test(dependsOnMethods = "stepA1")
  public void stepB2() {}

  @Test(
      groups = "g",
      dependsOnMethods = "org.testng.dependent.samples.issue3679.TransitiveRegexSample.stepB.*")
  public void stepC() {}

  @Test
  public void unrelated() {}
}
