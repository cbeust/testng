package org.testng.preserveorder.samples.issue3676;

import org.testng.annotations.Parameters;
import org.testng.annotations.Test;

/** Two methods that read the parameter of the {@code <include>} tag that schedules them. */
public class RepeatedIncludeSample {

  @Test
  @Parameters("id")
  public void f(String id) {}

  @Test
  @Parameters("id")
  public void g(String id) {}
}
