package org.testng.internal;

import java.lang.reflect.Method;
import org.jspecify.annotations.Nullable;
import org.testng.annotations.IDataProviderAnnotation;

/**
 * Describes the method of a dynamic data provider.
 *
 * <p>After the data provider ran, TestNG sets the method and the object to {@code null}. Then
 * TestNG itself no longer holds the class of the data provider. So the Java virtual machine (JVM)
 * can unload the class once nothing else uses it, for example the iterator that the data provider
 * returned. See {@link DataProviderLoader}.
 */
class DataProviderMethodRemovable extends DataProviderMethod {

  DataProviderMethodRemovable(
      @Nullable Object instance, Method method, IDataProviderAnnotation annotation) {
    super(instance, method, annotation);
  }

  /**
   * Replaces the object that TestNG calls the method on.
   *
   * @param instance the new object, or {@code null} to release the old one.
   */
  public void setInstance(@Nullable Object instance) {
    this.instance = instance;
  }

  /**
   * Replaces the data provider method.
   *
   * @param method the new method, or {@code null} to release the old one.
   */
  public void setMethod(@Nullable Method method) {
    this.method = method;
  }
}
