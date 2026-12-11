package org.testng.dependent.samples.pattern;

import org.testng.annotations.Test;

/** after depends on run, and run depends on the methods that the pattern names. */
public class PatternWithDependantSample {

  @Test
  public void init() {}

  @Test(dependsOnMethods = "init.*")
  public void run() {}

  @Test(dependsOnMethods = "run")
  public void after() {}
}
