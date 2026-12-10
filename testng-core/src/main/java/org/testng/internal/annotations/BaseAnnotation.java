package org.testng.internal.annotations;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import org.jspecify.annotations.Nullable;

/**
 * The base class of the objects that hold the values of a TestNG annotation. It can hold the class,
 * the method or the constructor that has the annotation.
 *
 * <p>TestNG does not call the setters. So each getter returns {@code null} unless other code sets
 * the value.
 */
public class BaseAnnotation {

  private @Nullable Class<?> m_testClass;
  private @Nullable Method m_method;
  private @Nullable Constructor m_constructor;

  /**
   * Returns the constructor that has the annotation.
   *
   * @return the constructor, or {@code null} when it is not set.
   */
  public @Nullable Constructor getConstructor() {
    return m_constructor;
  }

  /**
   * Sets the constructor that has the annotation.
   *
   * @param constructor the constructor.
   */
  public void setConstructor(Constructor constructor) {
    m_constructor = constructor;
  }

  /**
   * Returns the method that has the annotation.
   *
   * @return the method, or {@code null} when it is not set.
   */
  public @Nullable Method getMethod() {
    return m_method;
  }

  /**
   * Sets the method that has the annotation.
   *
   * @param method the method.
   */
  public void setMethod(Method method) {
    m_method = method;
  }

  /**
   * Returns the class that has the annotation.
   *
   * @return the class, or {@code null} when it is not set.
   */
  public @Nullable Class<?> getTestClass() {
    return m_testClass;
  }

  /**
   * Sets the class that has the annotation.
   *
   * @param testClass the class.
   */
  public void setTestClass(Class<?> testClass) {
    m_testClass = testClass;
  }
}
