package org.testng.dataprovider.samples;

import static org.assertj.core.api.Assertions.fail;

import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

/** A data provider with two rows, for a run again that names a row it does not return. */
public class MissingRowDataProviderSample {

  @DataProvider
  public Object[][] dp() {
    return new Object[][] {{"a"}, {"b"}};
  }

  @Test(dataProvider = "dp")
  public void test(String value) {
    fail();
  }
}
