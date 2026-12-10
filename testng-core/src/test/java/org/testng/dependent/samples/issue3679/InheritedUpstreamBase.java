package org.testng.dependent.samples.issue3679;

import org.testng.annotations.Test;

/** Base class whose test methods nested test classes inherit (GITHUB-3679). */
public class InheritedUpstreamBase {

  @Test
  public void prepOne() {}

  @Test
  public void prepTwo() {}

  @Test
  public void unrelated() {}
}
