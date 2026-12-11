package org.testng.concurrency.issue3723;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.testng.ITestListener;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.annotations.Test;
import org.testng.concurrency.samples.issue3723.InvocationTimeOutContractSample;
import org.testng.concurrency.samples.issue3723.PooledInvocationTimeOutSample;
import org.testng.concurrency.samples.issue3723.PooledMissingGroupSample;
import org.testng.concurrency.samples.issue3723.PooledSettingsSample;
import org.testng.internal.thread.ThreadTimeoutException;
import test.SimpleBaseTest;

public class IssueTest extends SimpleBaseTest {

  /**
   * Each invocation of a method with a {@code threadPoolSize} runs on a copy of the method. The
   * result of each invocation reports the settings of the method, as a method without a thread pool
   * does. With an invocationTimeOut, the invocations of a method without a thread pool run under
   * one timeout and give one result.
   */
  @Test(description = "GITHUB-3723")
  public void pooledInvocationsReportTheSettingsOfTheMethod() {
    TestNG testng = create(PooledSettingsSample.class);
    MethodSettings listener = new MethodSettings();
    testng.addListener(listener);
    testng.run();

    assertThat(listener.settings)
        .containsExactlyInAnyOrder(
            "notPooled dataDriven=true invocationTimeOut=10000 ignoreMissingDependencies=true",
            "pooled dataDriven=true invocationTimeOut=10000 ignoreMissingDependencies=true",
            "pooled dataDriven=true invocationTimeOut=10000 ignoreMissingDependencies=true");
  }

  /** The invocations of a method that ignores a missing group run, instead of being skipped. */
  @Test(description = "GITHUB-3723")
  public void pooledInvocationsIgnoreAMissingGroup() {
    TestNG testng = create(PooledMissingGroupSample.class);
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);
    testng.run();

    assertThat(listener.getSkippedTests()).isEmpty();
    assertThat(listener.getPassedTests()).hasSize(2);
  }

  /** The invocations of a method fail when they take longer than its invocationTimeOut. */
  @Test(description = "GITHUB-3723")
  public void pooledInvocationsFailAfterTheInvocationTimeOut() {
    TestNG testng = create(PooledInvocationTimeOutSample.class);
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);
    testng.run();

    assertThat(listener.getPassedTests()).isEmpty();
    assertThat(listener.getFailedTests())
        .hasSize(2)
        .allSatisfy(
            result -> assertThat(result.getThrowable()).isInstanceOf(ThreadTimeoutException.class));
  }

  /**
   * With a {@code threadPoolSize}, each invocation has the invocationTimeOut on its own. Four
   * invocations of 600 ms on two threads take 1200 ms, more than the invocationTimeOut of 1000 ms,
   * and all four pass. Without a thread pool, the invocations share the invocationTimeOut and give
   * one failed result.
   */
  @Test(description = "GITHUB-3723")
  public void onlyPooledInvocationsHaveTheInvocationTimeOutEach() {
    TestNG testng = create(InvocationTimeOutContractSample.class);
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);
    testng.run();

    assertThat(listener.getSkippedTests()).isEmpty();
    assertThat(listener.getPassedTests())
        .hasSize(4)
        .allSatisfy(result -> assertThat(result.getMethod().getMethodName()).isEqualTo("pooled"));
    assertThat(listener.getFailedTests())
        .singleElement()
        .satisfies(
            result -> {
              assertThat(result.getMethod().getMethodName()).isEqualTo("notPooled");
              assertThat(result.getThrowable()).isInstanceOf(ThreadTimeoutException.class);
            });
  }

  /** Records the settings that the method of each successful result reports. */
  public static class MethodSettings implements ITestListener {

    private final List<String> settings = new CopyOnWriteArrayList<>();

    @Override
    public void onTestSuccess(ITestResult result) {
      ITestNGMethod method = result.getMethod();
      settings.add(
          method.getMethodName()
              + " dataDriven="
              + method.isDataDriven()
              + " invocationTimeOut="
              + method.getInvocationTimeOut()
              + " ignoreMissingDependencies="
              + method.ignoreMissingDependencies());
    }
  }
}
