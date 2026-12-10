package org.testng.dependent.samples.issue3679;

import org.testng.annotations.Test;

/**
 * The {@code dependsOnMethods} value of {@code main} equals {@code sub.Target.prep} and also
 * matches {@code sub_Target.prep} as a regular expression (GITHUB-3679).
 */
public class ExactAndRegexSample {

  @Test(groups = "g", dependsOnMethods = "org.testng.dependent.samples.issue3679.sub.Target.prep")
  public void main() {}
}
