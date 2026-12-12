package org.testng.concurrency.samples.issue3723;

import org.testng.annotations.Test;

public class PooledMissingGroupSample {

  @Test(
      threadPoolSize = 2,
      invocationCount = 2,
      dependsOnGroups = "missing",
      ignoreMissingDependencies = true)
  public void pooled() {}
}
