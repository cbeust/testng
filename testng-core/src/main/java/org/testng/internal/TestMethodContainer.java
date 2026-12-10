package org.testng.internal;

import java.util.Arrays;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.testng.ITestNGMethod;

/**
 * Holds test methods that a supplier computes. The first call to {@link #getItems()} runs the
 * supplier and keeps the array. Later calls return the same array.
 *
 * <p>{@link #clearItems()} fills the kept array with {@code null} and drops it. So an array that an
 * earlier call returned loses its entries too. After that, each call to {@link #getItems()} runs
 * the supplier again and keeps nothing.
 */
public final class TestMethodContainer implements IContainer<ITestNGMethod> {

  private ITestNGMethod @Nullable [] methods;
  private final Supplier<ITestNGMethod[]> supplier;
  private boolean isCleared = false;

  /**
   * Creates a container that does not run the supplier until the first call to {@link #getItems()}.
   *
   * @param supplier computes the test methods.
   */
  public TestMethodContainer(Supplier<ITestNGMethod[]> supplier) {
    this.supplier = supplier;
  }

  @Override
  public ITestNGMethod[] getItems() {
    if (isCleared()) {
      // The kept array is gone. Compute the methods again, and do not keep them.
      return supplier.get();
    }
    if (methods == null) {
      // This is the first call. Compute the methods and keep them.
      methods = supplier.get();
    }
    return methods;
  }

  @Override
  public boolean isCleared() {
    return isCleared;
  }

  @Override
  public void clearItems() {
    if (isCleared) {
      return;
    }
    if (methods != null) {
      Arrays.fill(methods, null);
      methods = null;
    }
    isCleared = true;
  }
}
