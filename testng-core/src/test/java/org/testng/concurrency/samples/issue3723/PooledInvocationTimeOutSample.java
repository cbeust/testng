package org.testng.concurrency.samples.issue3723;

import org.testng.annotations.Test;

public class PooledInvocationTimeOutSample {

  @Test(threadPoolSize = 2, invocationCount = 2, invocationTimeOut = 100)
  public void pooled() throws InterruptedException {
    Thread.sleep(2_000);
  }
}
