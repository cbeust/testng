package org.testng.dependent.samples.issue3626;

import org.testng.annotations.Test;

/**
 * This class extends a nested test class and overrides its method. The value names the nested
 * class, which this class extends, so it names the override on this class.
 */
public class NestedBaseSubclassSample extends NestedBaseOwner.Base {

  @Override
  @Test
  public void prepare() {}

  @Test(dependsOnMethods = "org.testng.dependent.samples.issue3626.NestedBaseOwner$Base.prepare")
  public void afterPrepare() {}
}
