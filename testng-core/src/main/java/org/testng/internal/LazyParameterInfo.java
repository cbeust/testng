package org.testng.internal;

import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.testng.IFactoryInstance;

/**
 * Holds a test instance that a lazy {@code @Factory} on a constructor creates.
 *
 * <p>TestNG creates the instance at the first call of {@link #getInstance()}, and returns the same
 * instance after that. When the constructor throws, {@link #getInstance()} returns {@code null}
 * from then on, and {@link #getInstantiationFailure()} returns the failure. The class, the index
 * and the parameters are known before the instance exists. So the code that prepares the run can
 * read them, and does not create the instance too early.
 */
public class LazyParameterInfo implements IParameterInfo {

  private final FactoryInstance factoryInstance;
  private final Class<?> targetClass;
  private final Supplier<Object> creator;

  private final Object lock = new Object();
  private volatile boolean instantiated = false;
  private volatile @Nullable Object instance;
  private volatile @Nullable Throwable failure;

  /**
   * Keeps the code that creates the test instance, and does not run it yet. The first call of
   * {@link #getInstance()} runs it.
   *
   * @param factoryInstance the factory data of the instance.
   * @param targetClass the class of the instance.
   * @param creator the code that creates the instance.
   */
  public LazyParameterInfo(
      FactoryInstance factoryInstance, Class<?> targetClass, Supplier<Object> creator) {
    this.factoryInstance = factoryInstance;
    this.targetClass = targetClass;
    this.creator = creator;
  }

  @Override
  public @Nullable Object getInstance() {
    if (!instantiated) {
      synchronized (lock) {
        if (!instantiated) {
          try {
            Object created = creator.get();
            if (created == null) {
              throw new IllegalStateException("Factory instance creator returned null");
            }
            instance = created;
          } catch (Throwable t) {
            failure = t;
          } finally {
            instantiated = true;
          }
        }
      }
    }
    // Keep a failure of the constructor, and report it through getInstantiationFailure(). Do not
    // throw it here. If each call threw, TestNG could not build the skip result for this instance
    // without running into the failure again. After a failure, this method returns null.
    return instance;
  }

  @Override
  public @Nullable Throwable getInstantiationFailure() {
    return failure;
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

  @Override
  public Class<?> getTargetClass() {
    return targetClass;
  }

  @Override
  public boolean isLazilyInitialized() {
    return true;
  }

  @Override
  public boolean isInstanceInstantiated() {
    return instantiated && failure == null;
  }
}
