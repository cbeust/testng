package org.testng.internal;

import org.testng.IFactory;
import org.testng.IFactoryInstance;

/**
 * Describes one instance that a {@code @Factory} created, for users of TestNG.
 *
 * <p>This is the only object that holds the factory data of the instance. {@link ParameterInfo} and
 * {@link LazyParameterInfo} read it from here, and keep no copy. The object holds two numbers:
 *
 * <ul>
 *   <li>{@code invocationIndex}, the place of the first instance of the same factory call in the
 *       whole output of the factory. All the instances of one call share it. {@link
 *       IParameterInfo#getIndex()} returns it, as it did in 7.12.0. For a constructor factory, it
 *       is the number of the call, because each call creates one instance.
 *   <li>{@code slot}, the place of this instance among the instances of the same call. It is always
 *       0 for a constructor factory.
 * </ul>
 *
 * <p>{@link #getIndex()} returns their sum, the place of this instance in the whole output of the
 * factory.
 */
public final class FactoryInstance implements IFactoryInstance {

  private final int invocationIndex;
  private final int slot;
  private final Object[] parameters;
  private final IFactory factory;

  FactoryInstance(int invocationIndex, int slot, Object[] parameters, IFactory factory) {
    this.invocationIndex = invocationIndex;
    this.slot = slot;
    // Keep a copy. An Iterator<Object[]> data provider can return the same array for every row.
    // A listener reads getParameters() long after the data provider has moved on. Without the
    // copy, each instance of such a factory would report the last row.
    this.parameters = parameters.clone();
    this.factory = factory;
  }

  @Override
  public int getIndex() {
    return invocationIndex + slot;
  }

  @Override
  public Object[] getParameters() {
    return parameters.clone();
  }

  @Override
  public IFactory getFactory() {
    return factory;
  }

  /**
   * Returns the place, in the whole output of the factory, of the first instance of the factory
   * call that created this instance.
   */
  int getInvocationIndex() {
    return invocationIndex;
  }

  /**
   * Returns the copy of the parameters that this object keeps, not a new copy as {@link
   * #getParameters()} does. {@link IParameterInfo#getParameters()} uses it, because that method
   * returns the array itself, as it did in 7.12.0.
   */
  Object[] rawParameters() {
    return parameters;
  }
}
