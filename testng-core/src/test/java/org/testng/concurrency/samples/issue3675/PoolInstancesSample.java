package org.testng.concurrency.samples.issue3675;

import org.testng.annotations.Test;

public class PoolInstancesSample {

  @Test(invocationCount = 2)
  public void serial() {}

  @Test(invocationCount = 2, threadPoolSize = 2)
  public void pooled() {}
}
