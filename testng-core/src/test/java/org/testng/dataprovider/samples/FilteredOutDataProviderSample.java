package org.testng.dataprovider.samples;

import static org.assertj.core.api.Assertions.fail;

import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

/** Data providers with rows, whose {@code indices} leave out every row. */
public class FilteredOutDataProviderSample {

  @DataProvider(indices = 5)
  public Object[][] dp() {
    return new Object[][] {{"a"}, {"b"}};
  }

  @DataProvider(indices = 5, parallel = true)
  public Object[][] parallelDp() {
    return new Object[][] {{"a"}, {"b"}};
  }

  @Test(dataProvider = "dp")
  public void single(String value) {
    fail();
  }

  @Test(dataProvider = "dp", invocationCount = 3)
  public void sequential(String value) {
    fail();
  }

  @Test(dataProvider = "dp", invocationCount = 3, threadPoolSize = 2)
  public void pooled(String value) {
    fail();
  }

  @Test(dataProvider = "parallelDp")
  public void parallel(String value) {
    fail();
  }
}
