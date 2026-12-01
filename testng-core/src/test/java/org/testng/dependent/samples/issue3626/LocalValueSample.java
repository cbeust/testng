package org.testng.dependent.samples.issue3626;

import org.testng.annotations.Test;

/**
 * The unqualified value names the {@code prepare} method that this class inherits. The nested class
 * inherits the same method and fails it, and the value must not reach it.
 */
public class LocalValueSample extends TopLevelUpstream {

  @Test(dependsOnMethods = "prepare")
  public void afterOwnPrepare() {}

  public static class FailingSubclass extends TopLevelUpstream {

    @Override
    protected boolean failsInPrepare() {
      return true;
    }
  }
}
