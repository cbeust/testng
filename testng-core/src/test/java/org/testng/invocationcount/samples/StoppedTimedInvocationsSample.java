package org.testng.invocationcount.samples;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.jspecify.annotations.Nullable;
import org.testng.IRetryAnalyzer;
import org.testng.ITestResult;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

/**
 * Methods whose invocations a setup failure, a failure, the time-out or a retry ends before the
 * last one, with the {@code firstTimeOnly} and {@code lastTimeOnly} configuration methods around
 * them.
 */
public class StoppedTimedInvocationsSample {

  /** The names of the methods that ran, in the order they started. */
  public static final List<String> CALLS = new CopyOnWriteArrayList<>();

  /** Lets the second invocation of {@link TimedOut#f()} end. */
  public static volatile CountDownLatch release = new CountDownLatch(1);

  /** The thread that runs the second invocation of {@link TimedOut#f()}. */
  public static volatile @Nullable Thread worker;

  public static void reset() {
    CALLS.clear();
    release = new CountDownLatch(1);
    worker = null;
  }

  private static long invocationsOfF() {
    return CALLS.stream().filter("f"::equals).count();
  }

  public static class FailsOnTheSecondInvocation {
    @BeforeMethod(firstTimeOnly = true)
    public void beforeMethod() {
      CALLS.add("beforeMethod");
    }

    @Test(invocationCount = 3, invocationTimeOut = 10_000)
    public void f() {
      CALLS.add("f");
      if (invocationsOfF() == 2) {
        throw new IllegalStateException("second invocation");
      }
    }

    @AfterMethod(lastTimeOnly = true)
    public void afterMethod() {
      CALLS.add("afterMethod");
    }
  }

  /**
   * The second invocation of {@link #f()} ignores the interrupt at the time-out, and ends only when
   * the test counts down {@link #release}. The first invocation returns at once, so the second one
   * starts well before the time-out, also on a busy machine.
   */
  public static class TimedOut {
    @BeforeMethod(firstTimeOnly = true)
    public void beforeMethod() {
      CALLS.add("beforeMethod");
    }

    @Test(invocationCount = 3, invocationTimeOut = 2_000)
    public void f() {
      CALLS.add("f");
      if (invocationsOfF() == 2) {
        worker = Thread.currentThread();
        awaitIgnoringInterrupts(release);
      }
    }

    @AfterMethod(lastTimeOnly = true)
    public void afterMethod() {
      CALLS.add("afterMethod");
    }
  }

  /** The setup fails, so no invocation of {@link #f()} runs. */
  public static class SetUpFails {
    @BeforeMethod
    public void beforeMethod() {
      CALLS.add("beforeMethod");
      throw new IllegalStateException("setup");
    }

    @Test(invocationCount = 3, invocationTimeOut = 10_000)
    public void f() {
      CALLS.add("f");
    }

    @AfterMethod(lastTimeOnly = true, alwaysRun = true)
    public void afterMethod() {
      CALLS.add("afterMethod");
    }
  }

  /**
   * The second invocation of {@link #f()} fails, which ends the timed call. The retry runs the
   * three invocations again, and they pass.
   */
  public static class RetriedTimedCall {
    @BeforeMethod(firstTimeOnly = true)
    public void beforeMethod() {
      CALLS.add("beforeMethod");
    }

    @Test(invocationCount = 3, invocationTimeOut = 10_000, retryAnalyzer = RetryOnce.class)
    public void f() {
      CALLS.add("f");
      if (invocationsOfF() == 2) {
        throw new IllegalStateException("second invocation");
      }
    }

    @AfterMethod(lastTimeOnly = true)
    public void afterMethod() {
      CALLS.add("afterMethod");
    }
  }

  /** The last invocation of {@link #f()} fails, and its retry passes. No time-out. */
  public static class RetriedLastInvocation {
    @BeforeMethod(firstTimeOnly = true)
    public void beforeMethod() {
      CALLS.add("beforeMethod");
    }

    @Test(invocationCount = 2, retryAnalyzer = RetryOnce.class)
    public void f() {
      CALLS.add("f");
      if (invocationsOfF() == 2) {
        throw new IllegalStateException("second invocation");
      }
    }

    @AfterMethod(lastTimeOnly = true)
    public void afterMethod() {
      CALLS.add("afterMethod");
    }
  }

  /**
   * The timed call of {@link #f(int)} fails. The retry asks the data provider for the row again,
   * and the data provider fails, so the retry invokes nothing.
   */
  public static class RetryWithoutARow {
    private int rows;

    @DataProvider(cacheDataForTestRetries = false)
    public Object[][] once() {
      if (rows++ > 0) {
        throw new IllegalStateException("no row for the retry");
      }
      return new Object[][] {{1}};
    }

    @BeforeMethod(firstTimeOnly = true)
    public void beforeMethod() {
      CALLS.add("beforeMethod");
    }

    @Test(
        invocationCount = 2,
        invocationTimeOut = 10_000,
        dataProvider = "once",
        retryAnalyzer = RetryOnce.class)
    public void f(int row) {
      CALLS.add("f");
      throw new IllegalStateException("first invocation");
    }

    @AfterMethod(lastTimeOnly = true)
    public void afterMethod() {
      CALLS.add("afterMethod");
    }
  }

  /** Retries a failed method once. */
  public static class RetryOnce implements IRetryAnalyzer {
    private int retries;

    @Override
    public boolean retry(ITestResult result) {
      return retries++ < 1;
    }
  }

  private static void awaitIgnoringInterrupts(CountDownLatch latch) {
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
    boolean interrupted = false;
    while (true) {
      try {
        latch.await(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
        break;
      } catch (InterruptedException e) {
        interrupted = true;
      }
    }
    if (interrupted) {
      Thread.currentThread().interrupt();
    }
  }
}
