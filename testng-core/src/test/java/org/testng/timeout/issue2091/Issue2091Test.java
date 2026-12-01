package org.testng.timeout.issue2091;

import static org.assertj.core.api.Assertions.assertThat;

import org.testng.ITestResult;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.annotations.Test;
import org.testng.internal.thread.TestNGThreadFactory;
import org.testng.internal.thread.ThreadTimeoutException;
import org.testng.timeout.samples.issue2091.OverlappingRowsSample;
import org.testng.timeout.samples.issue2091.RepeatedRowsSample;
import test.SimpleBaseTest;

/**
 * TestNG runs each invocation of a timed method on a new executor. A row that times out and ignores
 * the interruption keeps its thread, so the next row runs beside it. Each executor used to start
 * its thread numbers at 1, which gave both threads the same name.
 */
public class Issue2091Test extends SimpleBaseTest {

  @Test(description = "GITHUB-2091")
  public void overlappingTimedInvocationsRunOnThreadsWithDistinctNames()
      throws InterruptedException {
    OverlappingRowsSample.reset();
    try {
      TestNG testng = create(OverlappingRowsSample.class);
      TestListenerAdapter tla = new TestListenerAdapter();
      testng.addListener(tla);
      testng.run();

      assertThat(tla.getFailedTests())
          .singleElement()
          .extracting(ITestResult::getThrowable)
          .isInstanceOf(ThreadTimeoutException.class);
      assertThat(tla.getPassedTests()).hasSize(1);
      assertThat(OverlappingRowsSample.firstRowAliveWhenSecondStarted()).isTrue();
      Thread first = OverlappingRowsSample.firstRowThread();
      Thread second = OverlappingRowsSample.secondRowThread();
      assertThat(first).isNotNull().isNotSameAs(second);
      assertThat(second).isNotNull();
      assertThat(second.getName()).isNotEqualTo(first.getName());
    } finally {
      OverlappingRowsSample.release();
      Thread first = OverlappingRowsSample.firstRowThread();
      if (first != null) {
        first.join(10_000);
        assertThat(first.isAlive()).as("first row still running after its release").isFalse();
      }
    }
  }

  @Test(description = "GITHUB-2091")
  public void repeatedTimedInvocationsRunOnThreadsWithDistinctNames() {
    RepeatedRowsSample.reset();
    TestNG testng = create(RepeatedRowsSample.class);
    TestListenerAdapter tla = new TestListenerAdapter();
    testng.addListener(tla);
    testng.run();

    assertThat(tla.getFailedTests()).isEmpty();
    assertThat(tla.getPassedTests()).hasSize(2 * RepeatedRowsSample.ROWS);
    assertThat(RepeatedRowsSample.timedThreadNames())
        .hasSize(RepeatedRowsSample.ROWS)
        .doesNotHaveDuplicates()
        .allMatch(name -> name.startsWith("TestNG-method=timed-"));
  }

  @Test(description = "GITHUB-2091: an invocation without a time-out stays on the runner's thread")
  public void untimedInvocationsAreNotMovedToAnExecutor() {
    RepeatedRowsSample.reset();
    TestNG testng = create(RepeatedRowsSample.class);
    Thread runner = Thread.currentThread();
    testng.run();

    assertThat(RepeatedRowsSample.untimedThreadNames())
        .hasSize(RepeatedRowsSample.ROWS)
        .containsOnly(runner.getName());
  }

  @Test(description = "GITHUB-2091: other thread pools still number their threads from 1")
  public void independentFactoriesStillNumberTheirThreadsFromOne() {
    TestNGThreadFactory first = new TestNGThreadFactory("pool");
    TestNGThreadFactory second = new TestNGThreadFactory("pool");

    assertThat(first.newThread(() -> {}).getName()).isEqualTo("TestNG-pool-1");
    assertThat(first.newThread(() -> {}).getName()).isEqualTo("TestNG-pool-2");
    assertThat(second.newThread(() -> {}).getName()).isEqualTo("TestNG-pool-1");
  }
}
