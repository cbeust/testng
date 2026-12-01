package org.testng.dependent.samples.issue3626;

import static org.assertj.core.api.Assertions.fail;

import org.testng.annotations.Test;

/** With {@code alwaysRun}, the test method runs after the method of the nested class fails. */
public class AlwaysRunSample {

  @Test(
      dependsOnMethods = "org.testng.dependent.samples.issue3626.AlwaysRunSample$Upstream.fails",
      alwaysRun = true)
  public void afterFailingUpstream() {}

  public static class Upstream {

    @Test
    public void fails() {
      fail("Upstream.fails failed on purpose");
    }
  }
}
