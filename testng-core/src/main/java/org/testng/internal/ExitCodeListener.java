package org.testng.internal;

import java.util.List;
import org.testng.IExecutionListener;
import org.testng.IReporter;
import org.testng.ISuite;
import org.testng.ISuiteResult;
import org.testng.ITestContext;
import org.testng.ITestListener;
import org.testng.ITestResult;
import org.testng.TestNGException;
import org.testng.xml.XmlSuite;

/**
 * Works out the exit status of a run.
 *
 * <p>{@link org.testng.TestNG} uses this listener in these ways:
 *
 * <ul>
 *   <li>As a test listener, it notes whether any test ran.
 *   <li>As a reporter, it reads the results of each {@code <test>}, and sets the bits of the {@link
 *       ExitCode}.
 *   <li>As an execution listener, it can fail a run in which TestNG skips every test. See {@link
 *       #failIfAllTestsSkipped()}.
 * </ul>
 */
public class ExitCodeListener implements ITestListener, IReporter, IExecutionListener {
  private volatile boolean hasTests = false;
  private final ExitCode status = new ExitCode();
  private boolean hasPassedTests = false;
  private boolean failIfAllTestsSkipped = false;

  /**
   * Makes {@link #onExecutionFinish()} throw a {@link TestNGException} when TestNG skips every test
   * and runs nothing. Then the exit status has only the skip bit, and no test passed.
   *
   * <p>The listener checks the passed tests too, because a passed test sets no bit of the exit
   * status.
   */
  public void failIfAllTestsSkipped() {
    this.failIfAllTestsSkipped = true;
  }

  /**
   * Returns the exit status that this listener works out.
   *
   * @return the exit status.
   */
  public ExitCode getStatus() {
    return status;
  }

  /**
   * Tells if no test started or ended in the run.
   *
   * @return {@code true} when the run has no test results.
   */
  public boolean noTestsFound() {
    return !hasTests;
  }

  @Override
  public void generateReport(
      List<XmlSuite> xmlSuites, List<ISuite> suites, String outputDirectory) {
    for (ISuite suite : suites) {
      for (ISuiteResult suiteResult : suite.getResults().values()) {
        ITestContext context = suiteResult.getTestContext();
        status.computeAndUpdate(context);
        hasPassedTests = hasPassedTests || context.getPassedTests().size() != 0;
      }
    }
  }

  @Override
  public void onTestStart(ITestResult result) {
    this.hasTests = true;
  }

  @Override
  public void onTestSuccess(ITestResult result) {
    this.hasTests = true;
  }

  @Override
  public void onTestFailure(ITestResult result) {
    this.hasTests = true;
  }

  @Override
  public void onTestSkipped(ITestResult result) {
    this.hasTests = true;
  }

  @Override
  public void onTestFailedButWithinSuccessPercentage(ITestResult result) {
    this.hasTests = true;
  }

  @Override
  public void onExecutionStart() {
    // TestNG keeps this listener for all its runs. A passed test of an earlier run must not count.
    hasPassedTests = false;
  }

  @Override
  public void onExecutionFinish() {
    if (failIfAllTestsSkipped
        && !hasPassedTests
        && (getStatus().getExitCode() == ExitCode.SKIPPED)) {
      throw new TestNGException("All tests were skipped. Nothing was run.");
    }
  }
}
