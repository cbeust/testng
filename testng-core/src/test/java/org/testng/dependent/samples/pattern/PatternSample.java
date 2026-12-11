package org.testng.dependent.samples.pattern;

import static org.assertj.core.api.Assertions.fail;

import org.testng.annotations.Test;

/** The pattern names init1 and init2. It must not name unrelated, which fails. */
public class PatternSample {

  @Test
  public void init1() {}

  @Test
  public void init2() {}

  @Test
  public void unrelated() {
    fail("unrelated failed on purpose");
  }

  @Test(dependsOnMethods = "init.*")
  public void run() {}
}
