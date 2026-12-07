package org.testng.internal;

import org.testng.IInstanceInfo;

/**
 * A test instance, and the class that TestNG reads its annotations from.
 *
 * <p>A {@code @Factory} method can return an array of these objects in place of the instances. Then
 * an instance can be a dynamic proxy or a mock object, and TestNG still knows its class.
 *
 * @param <T> the type of the instance.
 */
public class InstanceInfo<T> implements IInstanceInfo<T> {
  private final Class<T> m_instanceClass;
  private final T m_instance;

  /**
   * Pairs {@code instance} with the class that TestNG reads its annotations from.
   *
   * @param cls the class that TestNG reads the annotations from.
   * @param instance the instance that TestNG calls the test methods on.
   */
  public InstanceInfo(Class<T> cls, T instance) {
    m_instanceClass = cls;
    m_instance = instance;
  }

  @Override
  public T getInstance() {
    return m_instance;
  }

  @Override
  public Class<T> getInstanceClass() {
    return m_instanceClass;
  }
}
