package org.testng.dependent.samples.issue3679;

import org.testng.annotations.Test;

/**
 * The {@code dependsOnMethods} value of {@code main} is a regular expression. The methods it names
 * belong to no group, so a run filtered to {@code g} keeps them out unless the dependency pulls
 * them in (GITHUB-3679).
 */
public class RegexDependsOnSample {

  @Test
  public void prepOne() {}

  @Test
  public void prepTwo() {}

  @Test(groups = "g", dependsOnMethods = "prep.*")
  public void main() {}
}
