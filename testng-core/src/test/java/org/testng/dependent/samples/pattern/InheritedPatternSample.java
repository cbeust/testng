package org.testng.dependent.samples.pattern;

import static org.assertj.core.api.Assertions.fail;

import org.testng.annotations.Test;

/** The pattern names init1 and init2, which the class inherits. It must not name unrelated. */
public class InheritedPatternSample extends InheritedPatternBase {

  @Test
  public void unrelated() {
    fail("unrelated failed on purpose");
  }

  @Test(dependsOnMethods = "init.*")
  public void run() {}
}
