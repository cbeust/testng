package org.testng.invocationcount.samples;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

public class InvocationCountWithInvocationTimeOutTrueTrueTest {
  @BeforeMethod(firstTimeOnly = true)
  public void beforeMethod() {}

  @Test(invocationCount = 3, invocationTimeOut = 10_000)
  public void f() {}

  @AfterMethod(lastTimeOnly = true)
  public void afterMethod() {}
}
