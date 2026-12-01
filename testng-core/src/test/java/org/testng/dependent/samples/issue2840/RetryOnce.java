package org.testng.dependent.samples.issue2840;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.testng.IRetryAnalyzer;
import org.testng.ITestResult;

/** Retries each data-provider row once. */
public class RetryOnce implements IRetryAnalyzer {

  private final Set<List<Object>> retried = ConcurrentHashMap.newKeySet();

  @Override
  public boolean retry(ITestResult result) {
    return retried.add(Arrays.asList(result.getParameters()));
  }
}
