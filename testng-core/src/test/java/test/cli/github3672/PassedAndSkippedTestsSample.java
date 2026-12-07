package test.cli.github3672;

import org.testng.SkipException;
import org.testng.annotations.Test;

public class PassedAndSkippedTestsSample {
  @Test
  public void passes() {}

  @Test
  public void skips() {
    throw new SkipException("Simulating a test skip");
  }
}
