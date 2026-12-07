package org.testng.internal;

import org.testng.IFactoryInstance;

/**
 * Holds a test instance that a {@code @Factory} created, together with its factory data. The
 * instance exists before this object. {@link LazyParameterInfo} creates its instance later.
 */
public class ParameterInfo implements IParameterInfo {
  private final Object instance;
  private final FactoryInstance factoryInstance;

  /**
   * Creates the object.
   *
   * @param instance the test instance.
   * @param factoryInstance the factory data of the instance.
   */
  public ParameterInfo(Object instance, FactoryInstance factoryInstance) {
    this.instance = instance;
    this.factoryInstance = factoryInstance;
  }

  @Override
  public Object getInstance() {
    return instance;
  }

  @Override
  @Deprecated
  public int getIndex() {
    return factoryInstance.getInvocationIndex();
  }

  @Override
  public Object[] getParameters() {
    return factoryInstance.rawParameters();
  }

  @Override
  public IFactoryInstance getFactoryInstance() {
    return factoryInstance;
  }
}
