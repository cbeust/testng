package test.failedreporter.timeout;

import org.testng.annotations.Test;

public class TestTimeOutSample {
  @Test
  public void slow() throws InterruptedException {
    Thread.sleep(1_500);
  }
}
