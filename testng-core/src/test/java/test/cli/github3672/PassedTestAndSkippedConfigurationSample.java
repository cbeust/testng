package test.cli.github3672;

import org.testng.SkipException;
import org.testng.annotations.AfterClass;
import org.testng.annotations.Test;

public class PassedTestAndSkippedConfigurationSample {
  @Test
  public void passes() {}

  @AfterClass
  public void afterClass() {
    throw new SkipException("Simulating a configuration skip");
  }
}
