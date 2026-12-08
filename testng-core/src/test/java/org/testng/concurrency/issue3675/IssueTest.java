package org.testng.concurrency.issue3675;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;
import org.testng.ITestListener;
import org.testng.ITestResult;
import org.testng.TestNG;
import org.testng.annotations.Test;
import org.testng.concurrency.samples.issue3675.PoolInstancesSample;
import test.SimpleBaseTest;

public class IssueTest extends SimpleBaseTest {

  /**
   * Each invocation of a method with a {@code threadPoolSize} greater than 1 runs on a copy of the
   * method, and {@code ITestResult.getTestClass()} returns the test class of that copy. Its {@code
   * getInstances(true)} must return the test instances, as for a method without a thread pool.
   */
  @Test(description = "GITHUB-3675")
  public void pooledInvocationsGetTheTestInstances() {
    TestNG testng = create(PoolInstancesSample.class);
    TestClassInstances listener = new TestClassInstances();
    testng.addListener(listener);
    testng.run();

    assertThat(testng.getStatus()).isZero();
    assertThat(listener.results)
        .containsExactlyInAnyOrder(
            "serial [PoolInstancesSample] true",
            "serial [PoolInstancesSample] true",
            "pooled [PoolInstancesSample] true",
            "pooled [PoolInstancesSample] true");
  }

  /**
   * Records the classes of the instances that the test class of a result returns, and whether they
   * include the instance of the result.
   */
  public static class TestClassInstances implements ITestListener {

    private final List<String> results = new CopyOnWriteArrayList<>();

    @Override
    @SuppressWarnings("deprecation")
    public void onTestSuccess(ITestResult result) {
      Object[] instances = result.getTestClass().getInstances(true);
      results.add(
          result.getMethod().getMethodName()
              + " "
              + Arrays.stream(instances)
                  .map(instance -> instance.getClass().getSimpleName())
                  .collect(Collectors.toList())
              + " "
              + Arrays.asList(instances).contains(result.getInstance()));
    }
  }
}
