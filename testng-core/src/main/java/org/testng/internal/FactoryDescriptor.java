package org.testng.internal;

import org.testng.IFactory;

/**
 * Describes a {@code @Factory} for each instance that a {@link FactoryMethod} creates. Nobody can
 * change it.
 *
 * <p>Each instance gets this small object, not the {@link FactoryMethod} itself. A {@link
 * FactoryMethod} can change, and it holds the test context and the data provider objects. Each
 * instance keeps its factory for the whole run, so it would keep all of that in memory too.
 */
public final class FactoryDescriptor implements IFactory {

  private final String name;
  private final Class<?> declaringClass;
  private final boolean lazy;

  FactoryDescriptor(ConstructorOrMethod com, boolean lazy) {
    this.name = com.getName();
    this.declaringClass = com.getDeclaringClass();
    this.lazy = lazy;
  }

  @Override
  public String getName() {
    return name;
  }

  @Override
  public Class<?> getDeclaringClass() {
    return declaringClass;
  }

  @Override
  public boolean isLazy() {
    return lazy;
  }

  @Override
  public String toString() {
    return declaringClass.getName() + "." + name + (lazy ? " (lazy)" : "");
  }
}
