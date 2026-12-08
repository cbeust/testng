package org.testng.dependent.samples.issue3679;

import org.testng.annotations.Test;

/**
 * The {@code dependsOnMethods} value of {@code main} names {@link TopLevelPrepSample#prepare()}.
 * The nested subclass inherits that method and fails it, so the group closure must leave the nested
 * subclass out (GITHUB-3679).
 */
public class ExactTopLevelEligibilitySample {

  public static class NestedSubclass extends TopLevelPrepSample {

    @Override
    protected boolean failsInPrepare() {
      return true;
    }
  }

  @Test(
      groups = "g",
      dependsOnMethods = "org.testng.dependent.samples.issue3679.TopLevelPrepSample.prepare")
  public void main() {}
}
