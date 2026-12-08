package org.testng.invocationcount.samples.issue939;

import static org.testng.Assert.fail;

import java.util.concurrent.atomic.AtomicInteger;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

public class SuccessPercentageSample {

  @DataProvider(name = "oneRow")
  public static Object[][] oneRow() {
    return new Object[][] {{"row"}};
  }

  @DataProvider(name = "twoRows")
  public static Object[][] twoRows() {
    return new Object[][] {{"a", "c"}, {"b", "d"}};
  }

  /** Two rows whose parameters print alike: each reads [a, b, c]. */
  @DataProvider(name = "rowsThatPrintAlike")
  public static Object[][] rowsThatPrintAlike() {
    return new Object[][] {{"a, b", "c"}, {"a", "b, c"}};
  }

  @DataProvider(name = "twoRowsInParallel", parallel = true)
  public static Object[][] twoRowsInParallel() {
    return twoRows();
  }

  @DataProvider(name = "rowsThatPrintAlikeInParallel", parallel = true)
  public static Object[][] rowsThatPrintAlikeInParallel() {
    return rowsThatPrintAlike();
  }

  /** The class of GITHUB-939: invocations 2 and 4 fail, so 3 of the 5 invocations succeed. */
  public static class EvenInvocationsFailOfFiveAtNinetyPercent {
    private int invocation = 0;

    @Test(invocationCount = 5, successPercentage = 90)
    public void evenInvocationsFail() {
      invocation++;
      if (invocation % 2 == 0) {
        fail("Invocation " + invocation + " fails");
      }
    }
  }

  public static class AllFailOfThreeAtFiftyPercent {
    @Test(invocationCount = 3, successPercentage = 50)
    public void allFail() {
      fail("Every invocation fails");
    }
  }

  public static class AllFailOfFourAtFiftyPercent {
    @Test(invocationCount = 4, successPercentage = 50)
    public void allFail() {
      fail("Every invocation fails");
    }
  }

  public static class DataDrivenEvenInvocationsFailOfFiveAtNinetyPercent {
    private int invocation = 0;

    @Test(
        invocationCount = 5,
        successPercentage = 90,
        dataProvider = "oneRow",
        dataProviderClass = SuccessPercentageSample.class)
    public void evenInvocationsFail(String row) {
      invocation++;
      if (invocation % 2 == 0) {
        fail("Invocation " + invocation + " of " + row + " fails");
      }
    }
  }

  public static class DataDrivenAllFailOfFourAtFiftyPercent {
    @Test(
        invocationCount = 4,
        successPercentage = 50,
        dataProvider = "oneRow",
        dataProviderClass = SuccessPercentageSample.class)
    public void allFail(String row) {
      fail("Every invocation of " + row + " fails");
    }
  }

  /**
   * The invocations run in a thread pool, each as a clone of the method with an invocationCount of
   * 1, and share the 2 failures that 4 invocations at 50% allow.
   */
  public static class AllFailOfFourAtFiftyPercentInAPool {
    @Test(invocationCount = 4, threadPoolSize = 2, successPercentage = 50)
    public void allFail() {
      fail("Every invocation fails");
    }
  }

  public static class OneFailsOfFourAtFiftyPercentInAPool {
    private final AtomicInteger invocations = new AtomicInteger();

    @Test(invocationCount = 4, threadPoolSize = 2, successPercentage = 50)
    public void oneFails() {
      if (invocations.incrementAndGet() == 1) {
        fail("The first invocation to start fails");
      }
    }
  }

  public static class EvenInvocationsFailOfFiveAtNinetyPercentInAPool {
    private final AtomicInteger invocations = new AtomicInteger();

    @Test(invocationCount = 5, threadPoolSize = 2, successPercentage = 90)
    public void evenInvocationsFail() {
      int invocation = invocations.incrementAndGet();
      if (invocation % 2 == 0) {
        fail("Invocation " + invocation + " fails");
      }
    }
  }

  public static class DataDrivenAllFailOfFourAtFiftyPercentInAPool {
    @Test(
        invocationCount = 4,
        threadPoolSize = 2,
        successPercentage = 50,
        dataProvider = "oneRow",
        dataProviderClass = SuccessPercentageSample.class)
    public void allFail(String row) {
      fail("Every invocation of " + row + " fails");
    }
  }

  /** 2 invocations at 50% allow each row one failure. */
  public static class TwoRowsAllFailOfTwoAtFiftyPercent {
    @Test(
        invocationCount = 2,
        successPercentage = 50,
        dataProvider = "twoRows",
        dataProviderClass = SuccessPercentageSample.class)
    public void allFail(String first, String second) {
      fail("Every invocation of " + first + " | " + second + " fails");
    }
  }

  public static class RowsThatPrintAlikeAllFailOfTwoAtFiftyPercent {
    @Test(
        invocationCount = 2,
        successPercentage = 50,
        dataProvider = "rowsThatPrintAlike",
        dataProviderClass = SuccessPercentageSample.class)
    public void allFail(String first, String second) {
      fail("Every invocation of " + first + " | " + second + " fails");
    }
  }

  public static class TwoRowsAllFailOfTwoAtFiftyPercentInAPool {
    @Test(
        invocationCount = 2,
        threadPoolSize = 2,
        successPercentage = 50,
        dataProvider = "twoRows",
        dataProviderClass = SuccessPercentageSample.class)
    public void allFail(String first, String second) {
      fail("Every invocation of " + first + " | " + second + " fails");
    }
  }

  public static class RowsThatPrintAlikeAllFailOfTwoAtFiftyPercentInAPool {
    @Test(
        invocationCount = 2,
        threadPoolSize = 2,
        successPercentage = 50,
        dataProvider = "rowsThatPrintAlike",
        dataProviderClass = SuccessPercentageSample.class)
    public void allFail(String first, String second) {
      fail("Every invocation of " + first + " | " + second + " fails");
    }
  }

  public static class TwoRowsAllFailOfTwoAtFiftyPercentInParallel {
    @Test(
        invocationCount = 2,
        successPercentage = 50,
        dataProvider = "twoRowsInParallel",
        dataProviderClass = SuccessPercentageSample.class)
    public void allFail(String first, String second) {
      fail("Every invocation of " + first + " | " + second + " fails");
    }
  }

  public static class RowsThatPrintAlikeAllFailOfTwoAtFiftyPercentInParallel {
    @Test(
        invocationCount = 2,
        successPercentage = 50,
        dataProvider = "rowsThatPrintAlikeInParallel",
        dataProviderClass = SuccessPercentageSample.class)
    public void allFail(String first, String second) {
      fail("Every invocation of " + first + " | " + second + " fails");
    }
  }
}
