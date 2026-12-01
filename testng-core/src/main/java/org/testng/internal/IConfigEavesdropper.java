package org.testng.internal;

import org.testng.IResultMap;

/** Gives the configuration methods that have started, but have no result yet. */
public interface IConfigEavesdropper {
  /**
   * Returns the results of the configuration methods that have started, but not finished yet.
   * {@code SuiteRunner} reads them to list every method that TestNG invoked.
   *
   * @return the results.
   */
  IResultMap getConfigurationsScheduledForInvocation();
}
