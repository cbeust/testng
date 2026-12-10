package org.testng.dependent.samples.issue3679.sub;

import org.testng.annotations.Test;

/** Exact target for a {@code dependsOnMethods} value that also matches as a regex (GITHUB-3679). */
public class Target {

  @Test
  public void prep() {}
}
