package org.testng.timeout.samples.issue2091;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.jspecify.annotations.Nullable;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

/**
 * Runs two rows of one timed method. The first row overruns its time-out and ignores the
 * interruption, so it still runs when the second row starts. Each row records its thread.
 */
public class OverlappingRowsSample {

  private static volatile @Nullable Thread firstRowThread;
  private static volatile @Nullable Thread secondRowThread;
  private static volatile boolean firstRowAliveWhenSecondStarted;
  private static volatile CountDownLatch release = new CountDownLatch(1);

  public static void reset() {
    firstRowThread = null;
    secondRowThread = null;
    firstRowAliveWhenSecondStarted = false;
    release = new CountDownLatch(1);
  }

  /** Lets the first row finish. The second row calls it, and so does the test when it is done. */
  public static void release() {
    release.countDown();
  }

  public static @Nullable Thread firstRowThread() {
    return firstRowThread;
  }

  public static @Nullable Thread secondRowThread() {
    return secondRowThread;
  }

  public static boolean firstRowAliveWhenSecondStarted() {
    return firstRowAliveWhenSecondStarted;
  }

  @DataProvider
  public Object[][] rows() {
    return new Object[][] {{0}, {1}};
  }

  // The first row only ends once it is released, so it always times out. The time-out is only
  // there to make TestNG move on to the second row, and leaves that row plenty of time on slow CI.
  @Test(timeOut = 1_000, dataProvider = "rows")
  public void timed(int row) {
    Thread current = Thread.currentThread();
    if (row == 0) {
      firstRowThread = current;
      awaitReleaseIgnoringInterruption();
    } else {
      secondRowThread = current;
      Thread first = firstRowThread;
      firstRowAliveWhenSecondStarted = first != null && first.isAlive();
      release();
    }
  }

  // Ignores interruption, as the method in GITHUB-2091 does, but gives up after 30 seconds so a
  // broken run cannot leave the thread behind for good.
  private static void awaitReleaseIgnoringInterruption() {
    long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
    while (true) {
      long left = end - System.nanoTime();
      if (left <= 0) {
        return;
      }
      try {
        if (release.await(left, TimeUnit.NANOSECONDS)) {
          return;
        }
      } catch (InterruptedException ignored) {
        // Keep waiting: this is the thread that outlives its time-out.
      }
    }
  }
}
