package org.testng.invocationcount.samples.issue939;

import static org.testng.Assert.fail;

import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

public class SuccessPercentageSample {

  @DataProvider(name = "oneRow")
  public static Object[][] oneRow() {
    return new Object[][] {{"row"}};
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
}
