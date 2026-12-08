package org.testng.dataprovider.samples;

import static org.assertj.core.api.Assertions.fail;

import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

/** A method that depends on a method whose data provider indices leave out every row. */
public class FilteredOutDataProviderConsumerSample {

  @DataProvider(indices = 5)
  public Object[][] dp() {
    return new Object[][] {{"a"}, {"b"}};
  }

  @Test(dataProvider = "dp")
  public void producer(String value) {
    fail();
  }

  @Test(dependsOnMethods = "producer")
  public void consumer() {}
}
