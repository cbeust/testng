package org.testng.invocationcount.samples;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.jspecify.annotations.Nullable;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

/** Methods with an {@code invocationTimeOut} whose second invocation stops the invocations. */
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
   * the test counts down {@link #release}.
   */
  public static class TimedOut {
    @BeforeMethod(firstTimeOnly = true)
    public void beforeMethod() {
      CALLS.add("beforeMethod");
    }

    @Test(invocationCount = 3, invocationTimeOut = 500)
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
