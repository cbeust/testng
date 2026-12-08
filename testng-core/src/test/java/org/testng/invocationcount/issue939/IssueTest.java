package org.testng.invocationcount.issue939;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.testng.ITestListener;
import org.testng.ITestResult;
import org.testng.TestNG;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.invocationcount.samples.issue939.SuccessPercentageSample.AllFailOfFourAtFiftyPercent;
import org.testng.invocationcount.samples.issue939.SuccessPercentageSample.AllFailOfFourAtFiftyPercentInAPool;
import org.testng.invocationcount.samples.issue939.SuccessPercentageSample.AllFailOfThreeAtFiftyPercent;
import org.testng.invocationcount.samples.issue939.SuccessPercentageSample.DataDrivenAllFailOfFourAtFiftyPercent;
import org.testng.invocationcount.samples.issue939.SuccessPercentageSample.DataDrivenAllFailOfFourAtFiftyPercentInAPool;
import org.testng.invocationcount.samples.issue939.SuccessPercentageSample.DataDrivenEvenInvocationsFailOfFiveAtNinetyPercent;
import org.testng.invocationcount.samples.issue939.SuccessPercentageSample.EvenInvocationsFailOfFiveAtNinetyPercent;
import org.testng.invocationcount.samples.issue939.SuccessPercentageSample.EvenInvocationsFailOfFiveAtNinetyPercentInAPool;
import org.testng.invocationcount.samples.issue939.SuccessPercentageSample.OneFailsOfFourAtFiftyPercentInAPool;
import test.SimpleBaseTest;

public class IssueTest extends SimpleBaseTest {

  private static final String SUCCESS = "onTestSuccess";
  private static final String FAILURE = "onTestFailure";
  private static final String WITHIN = "onTestFailedButWithinSuccessPercentage";

  @Test(dataProvider = "dp", description = "GITHUB-939")
  public void aFailureIsWithinTheSuccessPercentageWhileTheFailuresAreWithinIt(
      Class<?> sample, List<String> expected) {
    TestNG testng = create(sample);
    Callbacks callbacks = new Callbacks();
    testng.addListener(callbacks);
    testng.run();
    assertThat(callbacks.inOrder).containsExactlyElementsOf(expected);
  }

  @DataProvider(name = "dp")
  public Object[][] dp() {
    return new Object[][] {
      // 5 invocations at 90% allow no failure: 4 successes are 80%.
      {
        EvenInvocationsFailOfFiveAtNinetyPercent.class,
        List.of(SUCCESS, FAILURE, SUCCESS, FAILURE, SUCCESS)
      },
      {
        DataDrivenEvenInvocationsFailOfFiveAtNinetyPercent.class,
        List.of(SUCCESS, FAILURE, SUCCESS, FAILURE, SUCCESS)
      },
      // 3 invocations at 50% allow one failure: 1 success is 33%.
      {AllFailOfThreeAtFiftyPercent.class, List.of(WITHIN, FAILURE, FAILURE)},
      // 4 invocations at 50% allow two failures: 2 successes are 50%.
      {AllFailOfFourAtFiftyPercent.class, List.of(WITHIN, WITHIN, FAILURE, FAILURE)},
      {DataDrivenAllFailOfFourAtFiftyPercent.class, List.of(WITHIN, WITHIN, FAILURE, FAILURE)},
    };
  }

  @Test(dataProvider = "pooled", description = "GITHUB-939")
  public void theInvocationsOfAThreadPoolShareTheFailuresAllowed(
      Class<?> sample, List<String> expected) {
    TestNG testng = create(sample);
    Callbacks callbacks = new Callbacks();
    testng.addListener(callbacks);
    testng.run();
    // The invocations run in parallel, so only the number of each outcome is fixed.
    assertThat(callbacks.inOrder).containsExactlyInAnyOrderElementsOf(expected);
  }

  @DataProvider(name = "pooled")
  public Object[][] pooled() {
    return new Object[][] {
      {AllFailOfFourAtFiftyPercentInAPool.class, List.of(WITHIN, WITHIN, FAILURE, FAILURE)},
      {OneFailsOfFourAtFiftyPercentInAPool.class, List.of(WITHIN, SUCCESS, SUCCESS, SUCCESS)},
      {
        EvenInvocationsFailOfFiveAtNinetyPercentInAPool.class,
        List.of(FAILURE, FAILURE, SUCCESS, SUCCESS, SUCCESS)
      },
      {
        DataDrivenAllFailOfFourAtFiftyPercentInAPool.class,
        List.of(WITHIN, WITHIN, FAILURE, FAILURE)
      },
    };
  }

  private static class Callbacks implements ITestListener {
    private final List<String> inOrder = Collections.synchronizedList(new ArrayList<>());

    @Override
    public void onTestSuccess(ITestResult result) {
      inOrder.add(SUCCESS);
    }

    @Override
    public void onTestFailure(ITestResult result) {
      inOrder.add(FAILURE);
    }

    @Override
    public void onTestFailedButWithinSuccessPercentage(ITestResult result) {
      inOrder.add(WITHIN);
    }
  }
}
