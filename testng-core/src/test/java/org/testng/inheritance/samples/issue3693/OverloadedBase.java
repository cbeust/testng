package org.testng.inheritance.samples.issue3693;

import java.lang.reflect.Method;
import org.testng.annotations.BeforeMethod;

public class OverloadedBase {
  @BeforeMethod
  public void setUp() {}

  /**
   * A dependency names a method without its parameter types, so an inheritance dependency on {@code
   * setUp()} also names this overload, which depends on a method of the subclass.
   */
  @BeforeMethod(dependsOnMethods = "beforeOverloaded")
  public void setUp(Method method) {}
}
