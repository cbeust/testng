package test.custom;

import org.testng.annotations.CustomAttribute;
import org.testng.annotations.Test;

public class PooledTestClassSample {

  @Test(
      threadPoolSize = 2,
      invocationCount = 3,
      attributes = @CustomAttribute(name = "owner", values = "qa"))
  public void pooled() {}
}
