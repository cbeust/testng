package org.testng.configuration.samples.issue3736;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Optional;
import org.testng.annotations.Parameters;
import org.testng.annotations.Test;

public class ClassParameterSample {

  /** The value of the parameter that each method got, in the order the methods ran. */
  public static final List<String> VALUES = new CopyOnWriteArrayList<>();

  @BeforeClass
  @Parameters("p")
  public void beforeClass(@Optional("none") String p) {
    VALUES.add("beforeClass " + p);
  }

  @Test
  @Parameters("p")
  public void test(@Optional("none") String p) {
    VALUES.add("test " + p);
  }

  @AfterClass
  @Parameters("p")
  public void afterClass(@Optional("none") String p) {
    VALUES.add("afterClass " + p);
  }
}
