package org.testng.preserveorder.samples.issue3676;

import org.testng.annotations.Test;

/**
 * {@code a} depends on the group of {@code b}. When a run includes the group of {@code a} and
 * {@code c} only, TestNG adds {@code b} to the run for {@code a}.
 */
public class GroupDependencySample {

  @Test(groups = "selected", dependsOnGroups = "dependency")
  public void a() {}

  @Test(groups = "dependency")
  public void b() {}

  @Test(groups = "selected")
  public void c() {}
}
