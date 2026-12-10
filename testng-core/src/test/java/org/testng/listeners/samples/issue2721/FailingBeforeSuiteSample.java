package org.testng.listeners.samples.issue2721;

import static org.testng.Assert.fail;

import org.testng.annotations.BeforeSuite;

public class FailingBeforeSuiteSample extends DataDrivenTestsSample {

  @BeforeSuite
  public void beforeSuite() {
    fail("The @BeforeSuite method fails");
  }
}
