package org.testng.internal.annotations;

import java.util.Collections;
import java.util.List;
import org.testng.IRetryDataProvider;
import org.testng.annotations.IDataProviderAnnotation;

/**
 * Holds the values of a {@code @DataProvider} annotation. An annotation transformer can change
 * them.
 */
public class DataProviderAnnotation extends BaseAnnotation implements IDataProviderAnnotation {

  private String m_name = "";
  private boolean m_parallel;
  private List<Integer> m_indices = Collections.emptyList();
  private boolean m_bubbleUpFailures = false;
  private Class<? extends IRetryDataProvider> retryUsing =
      IRetryDataProvider.DisableDataProviderRetries.class;

  private boolean cachedDataForTestRetries = true;

  @Override
  public boolean isParallel() {
    return m_parallel;
  }

  @Override
  public void setParallel(boolean parallel) {
    m_parallel = parallel;
  }

  @Override
  public String getName() {
    return m_name;
  }

  @Override
  public void setName(String name) {
    m_name = name;
  }

  @Override
  public List<Integer> getIndices() {
    return m_indices;
  }

  @Override
  public void setIndices(List<Integer> indices) {
    m_indices = indices;
  }

  @Override
  public void propagateFailureAsTestFailure() {
    m_bubbleUpFailures = true;
  }

  @Override
  public boolean isPropagateFailureAsTestFailure() {
    return m_bubbleUpFailures;
  }

  @Override
  public void setRetryUsing(Class<? extends IRetryDataProvider> retry) {
    this.retryUsing = retry;
  }

  @Override
  public Class<? extends IRetryDataProvider> retryUsing() {
    return retryUsing;
  }

  @Override
  public void cacheDataForTestRetries(boolean cache) {
    this.cachedDataForTestRetries = cache;
  }

  @Override
  public boolean isCacheDataForTestRetries() {
    return cachedDataForTestRetries;
  }
}
