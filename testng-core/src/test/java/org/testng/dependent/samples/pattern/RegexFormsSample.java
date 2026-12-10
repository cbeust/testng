package org.testng.dependent.samples.pattern;

import org.testng.annotations.Test;

/**
 * {@code DependsOnMethodsPatternTest} gives {@code follower} its {@code dependsOnMethods} value
 * through an annotation transformer, and runs the class with and without a filter on the group of
 * {@code follower}.
 */
public class RegexFormsSample extends RegexFormsBase {

  @Test
  public void init01() {}

  @Test
  public void init02() {}

  @Test
  public void init03() {}

  @Test
  public void init_One() {}

  @Test
  public void init_Two() {}

  @Test
  public void other() {}

  @Test(groups = "follower")
  public void follower() {}
}
