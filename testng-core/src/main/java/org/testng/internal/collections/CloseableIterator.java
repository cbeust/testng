package org.testng.internal.collections;

import java.util.Iterator;
import org.jspecify.annotations.Nullable;

/**
 * An {@link Iterator} that can hold a resource, such as a {@link java.util.stream.Stream}, until it
 * is closed. The code that uses the iterator must call {@link #close()} when it stops, whether or
 * not it read all the elements.
 *
 * <p>{@link #close()} does not throw a checked exception. A second call does nothing. For an
 * iterator that holds no resource, it does nothing.
 */
public interface CloseableIterator<T extends @Nullable Object> extends Iterator<T>, AutoCloseable {

  @Override
  void close();
}
