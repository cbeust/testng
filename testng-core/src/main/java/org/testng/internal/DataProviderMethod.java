package org.testng.internal;

import java.lang.reflect.Method;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.testng.IDataProviderMethod;
import org.testng.IRetryDataProvider;
import org.testng.annotations.IDataProviderAnnotation;

/**
 * Describes a method with {@link org.testng.annotations.DataProvider @DataProvider}, and the object
 * that TestNG calls it on.
 */
class DataProviderMethod implements IDataProviderMethod {

  /** The object that TestNG calls the method on, or {@code null} when there is none. */
  protected @Nullable Object instance;

  /**
   * The data provider method, or {@code null} after TestNG released the method of a dynamic data
   * provider.
   */
  protected @Nullable Method method;

  private final IDataProviderAnnotation annotation;

  DataProviderMethod(@Nullable Object instance, Method method, IDataProviderAnnotation annotation) {
    this.instance = instance;
    this.method = method;
    this.annotation = annotation;
  }

  @Override
  public @Nullable Object getInstance() {
    return instance;
  }

  @Override
  public @Nullable Method getMethod() {
    return method;
  }

  @Override
  public String getName() {
    return annotation.getName();
  }

  @Override
  public boolean isParallel() {
    return annotation.isParallel();
  }

  @Override
  public List<Integer> getIndices() {
    return annotation.getIndices();
  }

  @Override
  public boolean propagateFailureAsTestFailure() {
    return annotation.isPropagateFailureAsTestFailure();
  }

  @Override
  public Class<? extends IRetryDataProvider> retryUsing() {
    return annotation.retryUsing();
  }

  @Override
  public boolean cacheDataForTestRetries() {
    return annotation.isCacheDataForTestRetries();
  }
}
