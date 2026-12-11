package org.testng.dependent.samples.pattern;

import static org.assertj.core.api.Assertions.fail;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

/**
 * The pattern of {@code setup} names {@code init1}, which the class inherits, and {@code init2},
 * and the pattern of {@code teardown} names {@code done1} and {@code done2}. They must not name the
 * other configuration methods of the same kind, such as {@code unrelatedCleanup}, which fails. The
 * {@code @AfterMethod} methods run after a failure ({@code alwaysRun}), so {@code teardown} is
 * skipped only when {@code done1} or {@code done2} fails or is skipped, whatever the order of the
 * methods.
 */
public class ConfigurationPatternSample extends ConfigurationPatternBase {

  @BeforeMethod
  public void init2() {}

  @BeforeMethod
  public void unrelatedSetup() {}

  @BeforeMethod(dependsOnMethods = "init.*")
  public void setup() {}

  // With the name of the superclass, the value names init1 without the retry.
  @BeforeMethod(
      dependsOnMethods = "org.testng.dependent.samples.pattern.ConfigurationPatternBase.init.*")
  public void baseSetup() {}

  @Test
  public void run() {}

  @AfterMethod(alwaysRun = true)
  public void done1() {}

  @AfterMethod(alwaysRun = true)
  public void done2() {}

  @AfterMethod(alwaysRun = true)
  public void unrelatedCleanup() {
    fail("unrelatedCleanup failed on purpose");
  }

  @AfterMethod(alwaysRun = true, dependsOnMethods = "done.*")
  public void teardown() {}
}
