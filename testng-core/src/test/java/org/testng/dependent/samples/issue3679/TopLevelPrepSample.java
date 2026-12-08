package org.testng.dependent.samples.issue3679;

import static org.assertj.core.api.Assertions.fail;

import org.testng.annotations.Test;

/** Top-level upstream class whose {@code prepare} method can pass or fail (GITHUB-3679). */
public class TopLevelPrepSample {

  protected boolean failsInPrepare() {
    return false;
  }

  @Test
  public void prepare() {
    if (failsInPrepare()) {
      fail("nested subclass prepare must stay out");
    }
  }
}
