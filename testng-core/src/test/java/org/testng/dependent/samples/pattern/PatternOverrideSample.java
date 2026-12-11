package org.testng.dependent.samples.pattern;

import static org.assertj.core.api.Assertions.fail;

import org.testng.annotations.Test;

/**
 * The pattern follows the name of the superclass, and names the override of prepare. It must not
 * name unrelated, which fails.
 */
public class PatternOverrideSample extends PatternOverrideBase {

  @Override
  @Test
  public void prepare() {}

  @Test
  public void unrelated() {
    fail("unrelated failed on purpose");
  }

  @Test(dependsOnMethods = "org.testng.dependent.samples.pattern.PatternOverrideBase.prep.*")
  public void afterPrepare() {}
}
