package org.testng.dependent.samples.issue3626;

import org.testng.annotations.Test;

/**
 * This class extends a nested test class and inherits its method. TestNG qualifies the unqualified
 * value with the nested class, which declares the method, so the value names the copy on this
 * class.
 */
public class NestedBaseInheritingSample extends NestedBaseOwner.Base {

  @Test(dependsOnMethods = "prepare")
  public void afterPrepare() {}
}
