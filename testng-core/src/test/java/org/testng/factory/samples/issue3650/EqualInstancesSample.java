package org.testng.factory.samples.issue3650;

import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Factory;
import org.testng.annotations.Test;

/** The {@code @Factory} makes three test instances, and every instance equals every other one. */
public class EqualInstancesSample {

  private final String name;

  @Factory(dataProvider = "names")
  public EqualInstancesSample(String name) {
    this.name = name;
  }

  @DataProvider
  public static Object[][] names() {
    return new Object[][] {{"first"}, {"second"}, {"third"}};
  }

  @BeforeClass
  public void beforeClass() {}

  @Test
  public void testOne() {}

  @Test
  public void testTwo() {}

  @AfterClass
  public void afterClass() {}

  public String getName() {
    return name;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof EqualInstancesSample;
  }

  @Override
  public int hashCode() {
    return 0;
  }
}
