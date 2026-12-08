package org.testng.dependent.samples.issue3679;

import org.testng.annotations.Test;

/**
 * The {@code dependsOnMethods} value of {@code main} starts with the binary name of {@code Inner}
 * and ends with a regular expression. Only the matching methods of {@code Inner} join a run
 * filtered to {@code g} (GITHUB-3679).
 */
public class NestedClassNamedRegexSample {

  public static class Inner {

    @Test
    public void prepOne() {}

    @Test
    public void prepTwo() {}

    @Test
    public void unrelated() {}
  }

  @Test(
      groups = "g",
      dependsOnMethods =
          "org.testng.dependent.samples.issue3679.NestedClassNamedRegexSample$Inner.prep.*")
  public void main() {}
}
