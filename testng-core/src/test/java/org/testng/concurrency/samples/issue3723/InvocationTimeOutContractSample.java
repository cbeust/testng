package org.testng.concurrency.samples.issue3723;

import org.testng.annotations.Test;

public class InvocationTimeOutContractSample {

  @Test(threadPoolSize = 2, invocationCount = 4, invocationTimeOut = 1_000)
  public void pooled() throws InterruptedException {
    Thread.sleep(600);
  }

  @Test(invocationCount = 4, invocationTimeOut = 1_000)
  public void notPooled() throws InterruptedException {
    Thread.sleep(600);
  }
}
