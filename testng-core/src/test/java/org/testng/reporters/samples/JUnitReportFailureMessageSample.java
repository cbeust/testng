package org.testng.reporters.samples;

import org.testng.annotations.Test;

/** Fails with a message that spans lines, as an AssertJ assertion does. */
public class JUnitReportFailureMessageSample {

  public static final String MESSAGE = "\nExpecting actual:\n  1\nto be equal to:\n  2\n";

  @Test
  public void fails() {
    throw new AssertionError(MESSAGE);
  }
}
