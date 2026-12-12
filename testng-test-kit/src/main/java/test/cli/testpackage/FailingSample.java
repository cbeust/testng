package test.cli.testpackage;

import org.testng.annotations.Test;

/** A failure fixture for the command line suite's failed-run XML. */
public class FailingSample {
  @Test
  public void fails() {
    throw new IllegalStateException("Expected failure for failed-suite rerun");
  }
}
