package org.testng.dependent.samples.issue3626;

import static org.assertj.core.api.Assertions.fail;

import org.testng.annotations.Test;

/**
 * A top-level test class. Nested classes of {@link TopLevelValueSample} and {@link
 * LocalValueSample} extend it, and their copy of {@link #prepare()} fails.
 */
public class TopLevelUpstream {

  @Test
  public void prepare() {
    if (failsInPrepare()) {
      fail(getClass().getSimpleName() + ".prepare failed on purpose");
    }
  }

  protected boolean failsInPrepare() {
    return false;
  }
}
