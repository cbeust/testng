package org.testng.dependent.samples.issue3679;

import org.testng.annotations.Test;

/**
 * The {@code dependsOnMethods} value of {@code main} is a regular expression that matches the
 * qualified name of every method. A method of another nested test class stays out of what the value
 * names at run time (GITHUB-141), so a run filtered to {@code g} must keep {@code Inner.prep} out
 * even though the value matches it in the group closure (GITHUB-3679).
 */
public class NestedClassRegexSample {

  public static class Inner {

    @Test
    public void prep() {}
  }

  @Test
  public void helper() {}

  @Test(groups = "g", dependsOnMethods = ".*")
  public void main() {}
}
