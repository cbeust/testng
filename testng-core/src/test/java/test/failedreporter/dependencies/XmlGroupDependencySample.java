package test.failedreporter.dependencies;

import org.testng.annotations.Test;

/** The XML of the test makes the group {@code run} depend on the group {@code setup}. */
public class XmlGroupDependencySample {
  @Test(groups = "setup")
  public void setup() {
    throw new IllegalStateException("setup fails");
  }

  @Test(groups = "run")
  public void run() {}
}
