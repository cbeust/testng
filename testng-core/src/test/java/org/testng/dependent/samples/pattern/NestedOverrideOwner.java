package org.testng.dependent.samples.pattern;

import static org.assertj.core.api.Assertions.fail;

import org.testng.annotations.Test;

public class NestedOverrideOwner {

  public static class Base {

    @Test
    public void prepare() {}
  }

  /** The value names prepare through the nested superclass, and so names the override. */
  public static class Child extends Base {

    @Override
    @Test
    public void prepare() {
      fail("Child.prepare failed on purpose");
    }

    @Test(
        dependsOnMethods = "org.testng.dependent.samples.pattern.NestedOverrideOwner$Base.prepare")
    public void afterPrepare() {}
  }
}
