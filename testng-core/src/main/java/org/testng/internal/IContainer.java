package org.testng.internal;

/**
 * Holds items, and can release them to free memory.
 *
 * @param <M> the type of the items.
 */
public interface IContainer<M> {

  /**
   * Returns the items that the container holds. An implementation can compute them at the first
   * call. {@link TestMethodContainer} does that.
   *
   * @return the items.
   */
  M[] getItems();

  /**
   * Releases the items that the container keeps. An implementation can still return items after
   * that. For example, {@link TestMethodContainer} then computes them again at each call of {@link
   * #getItems()}.
   */
  void clearItems();

  /**
   * Tells if {@link #clearItems()} was called.
   *
   * @return {@code true} when the items were released.
   */
  boolean isCleared();
}
