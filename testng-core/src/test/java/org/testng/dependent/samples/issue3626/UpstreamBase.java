package org.testng.dependent.samples.issue3626;

import static org.assertj.core.api.Assertions.fail;

import org.testng.annotations.Test;

/** The base class of {@link InheritedUpstreamSample.Upstream}, which inherits its test methods. */
public abstract class UpstreamBase {

  @Test
  public void passes() {}

  @Test
  public void fails() {
    fail("Upstream.fails failed on purpose");
  }
}
