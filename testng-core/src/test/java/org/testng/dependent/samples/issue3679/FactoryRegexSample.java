package org.testng.dependent.samples.issue3679;

import org.testng.annotations.Factory;
import org.testng.annotations.Test;

/**
 * Multiple {@code @Factory} instances where {@code main} uses a regular expression in {@code
 * dependsOnMethods} under a group filter (GITHUB-3679).
 */
public class FactoryRegexSample {

  private final String id;

  public FactoryRegexSample(String id) {
    this.id = id;
  }

  @Factory
  public static Object[] instances() {
    return new Object[] {new FactoryRegexSample("first"), new FactoryRegexSample("second")};
  }

  public String id() {
    return id;
  }

  @Test
  public void prepOne() {}

  @Test
  public void prepTwo() {}

  @Test
  public void unrelated() {}

  @Test(
      groups = "g",
      dependsOnMethods = "org.testng.dependent.samples.issue3679.FactoryRegexSample.prep.*")
  public void main() {}
}
