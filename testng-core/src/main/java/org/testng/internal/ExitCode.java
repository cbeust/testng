package org.testng.internal;

import java.util.BitSet;
import org.jspecify.annotations.Nullable;
import org.testng.IResultMap;
import org.testng.ITestContext;

/**
 * The exit status of a run, as a sum of bits.
 *
 * <ul>
 *   <li>{@link #FAILED}, 1, when a test or a configuration method failed.
 *   <li>{@link #SKIPPED}, 2, when a test or a configuration method was skipped.
 *   <li>4 when a test failed within its success percentage.
 * </ul>
 *
 * <p>For example, 3 means that something failed and something was skipped. {@link #HAS_NO_TEST}, 8,
 * is not a bit of this object. {@link org.testng.TestNG#getStatus()} returns it for a run with no
 * test results.
 */
public class ExitCode {

  /** The status of a run that has no test results. */
  public static final int HAS_NO_TEST = 8;

  private static final int FAILED_WITHIN_SUCCESS = 4;
  /** The bit for a skipped test or configuration method. */
  public static final int SKIPPED = 2;
  /** The bit for a failed test or configuration method. */
  public static final int FAILED = 1;

  private static final int SIZE = 3;

  private final BitSet exitCodeBits;

  ExitCode() {
    this(new BitSet(SIZE));
  }

  /**
   * Tells if {@code returnCode} has the bit for a test that failed within its success percentage.
   *
   * @param returnCode an exit status.
   * @return {@code true} when the bit is set.
   */
  public static boolean hasFailureWithinSuccessPercentage(int returnCode) {
    return (returnCode & FAILED_WITHIN_SUCCESS) == FAILED_WITHIN_SUCCESS;
  }

  /**
   * Tells if {@code returnCode} has the bit for a skipped test or configuration method.
   *
   * @param returnCode an exit status.
   * @return {@code true} when the bit is set.
   */
  public static boolean hasSkipped(int returnCode) {
    return (returnCode & SKIPPED) == SKIPPED;
  }

  /**
   * Tells if {@code returnCode} has the bit for a failed test or configuration method.
   *
   * @param returnCode an exit status.
   * @return {@code true} when the bit is set.
   */
  public static boolean hasFailure(int returnCode) {
    return (returnCode & FAILED) == FAILED;
  }

  /**
   * Creates an exit code that has only the failure bit.
   *
   * @return the new exit code.
   */
  public static ExitCode newExitCodeRepresentingFailure() {
    BitSet bitSet = new BitSet(SIZE);
    bitSet.set(0, true);
    bitSet.set(1, false);
    bitSet.set(2, false);

    return new ExitCode(bitSet);
  }

  private ExitCode(BitSet exitCodeBits) {
    this.exitCodeBits = exitCodeBits;
  }

  void computeAndUpdate(ITestContext context) {
    computeAndUpdate(0, context.getFailedTests(), context.getFailedConfigurations());
    computeAndUpdate(1, context.getSkippedTests(), context.getSkippedConfigurations());
    computeAndUpdate(2, context.getFailedButWithinSuccessPercentageTests(), null);
  }

  private void computeAndUpdate(
      int index, IResultMap testResults, @Nullable IResultMap configResults) {
    boolean containsResults = testResults.size() != 0;
    if (configResults != null) {
      containsResults = containsResults || configResults.size() != 0;
    }
    if (containsResults) {
      this.exitCodeBits.set(index);
    }
  }

  /** Tells if a test or a configuration method failed. */
  public boolean hasFailure() {
    return exitCodeBits.get(0);
  }

  /** Tells if a test or a configuration method was skipped. */
  public boolean hasSkip() {
    return exitCodeBits.get(1);
  }

  /** Tells if a test failed within its success percentage. */
  public boolean hasFailureWithinSuccessPercentage() {
    return exitCodeBits.get(2);
  }

  /**
   * Returns the exit status, the sum of the bits that are set.
   *
   * @return the exit status, from 0 to 7.
   */
  public int getExitCode() {
    int exitCode = 0;
    for (int i = 0; i < exitCodeBits.length(); i++) {
      if (exitCodeBits.get(i)) {
        exitCode = exitCode | (1 << i);
      }
    }

    return exitCode;
  }
}
