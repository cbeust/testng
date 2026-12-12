package org.testng.invocationcount.samples;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.internal.invokers.InvokeMethodRunnable;

/** Methods with four invocations each, which record each run of their body. */
public class TimedInvocationsSample {

  /** A body that ran on no time-out. */
  public static final String NO_TIME_OUT = "no time-out";

  /** A body that ran in the thread that waits for the time-out. */
  public static final String SAME_THREAD = "same thread";

  /** A body that ran in a thread of its own, which TestNG stops waiting for at the time-out. */
  public static final String OWN_THREAD = "own thread";

  /** The runs of the body of each sample. */
  public static final Map<Class<?>, AtomicInteger> RUNS = new ConcurrentHashMap<>();

  /** The ways the bodies ran: {@link #NO_TIME_OUT}, {@link #SAME_THREAD} or {@link #OWN_THREAD}. */
  public static final Set<String> PATHS = ConcurrentHashMap.newKeySet();

  public static void reset() {
    RUNS.clear();
    PATHS.clear();
  }

  public static int runsOf(Class<?> sample) {
    AtomicInteger runs = RUNS.get(sample);
    return runs == null ? 0 : runs.get();
  }

  private static void ran(Class<?> sample) {
    RUNS.computeIfAbsent(sample, key -> new AtomicInteger()).incrementAndGet();
    PATHS.add(path());
  }

  private static String path() {
    boolean timed = false;
    for (StackTraceElement frame : new Throwable().getStackTrace()) {
      if ("invokeWithTimeoutWithNoExecutor".equals(frame.getMethodName())) {
        return SAME_THREAD;
      }
      timed |= InvokeMethodRunnable.class.getName().equals(frame.getClassName());
    }
    return timed ? OWN_THREAD : NO_TIME_OUT;
  }

  public static class WithoutTimeOut {
    @Test(invocationCount = 4)
    public void f() {
      ran(getClass());
    }
  }

  public static class WithTimeOut {
    @Test(invocationCount = 4, timeOut = 10_000)
    public void f() {
      ran(getClass());
    }
  }

  public static class WithInvocationTimeOut {
    @Test(invocationCount = 4, invocationTimeOut = 10_000)
    public void f() {
      ran(getClass());
    }
  }

  public static class WithTimeOutOnAThreadPool {
    @Test(threadPoolSize = 2, invocationCount = 4, timeOut = 10_000)
    public void f() {
      ran(getClass());
    }
  }

  public static class WithInvocationTimeOutOnAThreadPool {
    @Test(threadPoolSize = 2, invocationCount = 4, invocationTimeOut = 10_000)
    public void f() {
      ran(getClass());
    }
  }

  /** Two rows, each with two invocations. */
  public static class WithInvocationTimeOutAndRows {
    @DataProvider
    public Object[][] rows() {
      return new Object[][] {{1}, {2}};
    }

    @Test(invocationCount = 2, invocationTimeOut = 10_000, dataProvider = "rows")
    public void f(int row) {
      ran(getClass());
    }
  }
}
