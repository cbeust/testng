package org.testng.timeout.samples.issue2091;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

/**
 * Runs rows of a timed method that all finish in time, and rows of the same method without a
 * time-out. Each row records the name of the thread it ran on.
 */
public class RepeatedRowsSample {

  public static final int ROWS = 5;

  private static final List<String> timedThreadNames = new CopyOnWriteArrayList<>();
  private static final List<String> untimedThreadNames = new CopyOnWriteArrayList<>();

  public static void reset() {
    timedThreadNames.clear();
    untimedThreadNames.clear();
  }

  public static List<String> timedThreadNames() {
    return timedThreadNames;
  }

  public static List<String> untimedThreadNames() {
    return untimedThreadNames;
  }

  @DataProvider
  public Object[][] rows() {
    Object[][] rows = new Object[ROWS][];
    for (int i = 0; i < ROWS; i++) {
      rows[i] = new Object[] {i};
    }
    return rows;
  }

  @Test(timeOut = 10_000, dataProvider = "rows")
  public void timed(int row) {
    timedThreadNames.add(Thread.currentThread().getName());
  }

  @Test(dataProvider = "rows")
  public void untimed(int row) {
    untimedThreadNames.add(Thread.currentThread().getName());
  }
}
