package org.testng.dependent.samples.issue3626;

import org.testng.annotations.Test;

/**
 * The value names a method of the top-level class {@link TopLevelUpstream}. The nested class
 * inherits that method and fails it, and the value must not reach it.
 */
public class TopLevelValueSample {

  @Test(dependsOnMethods = "org.testng.dependent.samples.issue3626.TopLevelUpstream.prepare")
  public void afterTopLevelUpstream() {}

  public static class FailingSubclass extends TopLevelUpstream {

    @Override
    protected boolean failsInPrepare() {
      return true;
    }
  }
}
