package org.testng.invocationcount.samples;

import org.testng.annotations.Test;

public class TimedInvocationsSample {

  public static class WithoutTimeOut {
    @Test(invocationCount = 4)
    public void f() {}
  }

  public static class WithTimeOut {
    @Test(invocationCount = 4, timeOut = 10_000)
    public void f() {}
  }

  public static class WithInvocationTimeOut {
    @Test(invocationCount = 4, invocationTimeOut = 10_000)
    public void f() {}
  }

  public static class WithTimeOutOnAThreadPool {
    @Test(threadPoolSize = 2, invocationCount = 4, timeOut = 10_000)
    public void f() {}
  }

  public static class WithInvocationTimeOutOnAThreadPool {
    @Test(threadPoolSize = 2, invocationCount = 4, invocationTimeOut = 10_000)
    public void f() {}
  }
}
