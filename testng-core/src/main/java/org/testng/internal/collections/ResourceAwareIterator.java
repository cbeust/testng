package org.testng.internal.collections;

import java.lang.reflect.GenericArrayType;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.WildcardType;
import java.util.Iterator;
import org.jspecify.annotations.Nullable;
import org.testng.internal.Utils;

/**
 * An iterator that reads its elements from another iterator, and closes a resource on {@link
 * #close()}. TestNG wraps the result of each data provider in one. For a data provider that returns
 * a {@link java.util.stream.Stream}, the resource is that stream.
 *
 * <p>The iterator reads one element from the other iterator for each call to {@link #next()}. The
 * resource stays open until a caller calls {@link #close()}. Reading the last element does not
 * close it. When there is no resource, {@link #close()} does nothing.
 */
public class ResourceAwareIterator<T extends @Nullable Object> implements CloseableIterator<T> {

  private final Iterator<? extends T> delegate;
  private final @Nullable AutoCloseable resource;
  private boolean closed;

  /**
   * Creates an iterator that reads from {@code delegate} and closes {@code resource}.
   *
   * @param delegate the iterator that gives the elements.
   * @param resource the resource to close on {@link #close()}, or {@code null} when there is
   *     nothing to close.
   */
  public ResourceAwareIterator(Iterator<? extends T> delegate, @Nullable AutoCloseable resource) {
    this.delegate = delegate;
    this.resource = resource;
  }

  /**
   * Creates an iterator of rows for a data provider that returns an {@code Iterator} or a {@code
   * Stream}. The declared return type of the data provider decides the shape of each row:
   *
   * <ul>
   *   <li>When the return type has no type argument, each element is a row as it is.
   *   <li>When the first type argument is an array of objects, such as {@code Object[]} or {@code
   *       T[]}, each element is a row as it is.
   *   <li>For any other first type argument, each element becomes a row with one value. So for
   *       {@code Stream<List<Object[]>>}, each list is one value. A wildcard such as {@code ?
   *       extends Object[]} also counts as another type, so each array becomes one value
   *       (GITHUB-3735).
   * </ul>
   *
   * @param iterator the iterator that the data provider returns, or the iterator of its stream.
   * @param returnType the declared generic return type of the data provider method.
   * @param resource the resource to close on {@link #close()}, such as the stream that {@code
   *     iterator} reads, or {@code null} when there is nothing to close.
   * @return an iterator of rows.
   */
  public static CloseableIterator<Object @Nullable []> forDataProvider(
      Iterator<Object> iterator, Type returnType, @Nullable AutoCloseable resource) {
    return new ResourceAwareIterator<>(toObjectArrayIterator(iterator, returnType), resource);
  }

  @SuppressWarnings("unchecked")
  private static Iterator<? extends Object @Nullable []> toObjectArrayIterator(
      Iterator<Object> iterator, Type returnType) {
    if (!(returnType instanceof ParameterizedType)) {
      // A raw Iterator or Stream. The data provider must give rows of the right shape.
      return (Iterator<Object @Nullable []>) (Iterator<?>) iterator;
    }

    // Read only the first type argument of the declared return type. An element is a row as it is
    // when that type is an array of objects, not of primitives. Any other element becomes a row
    // with one value. So a Stream<List<Object[]>> gives one List<Object[]> value for each row,
    // and not a row of Object[] values.
    Type elementType = ((ParameterizedType) returnType).getActualTypeArguments()[0];
    if (isObjectArrayRow(elementType)) {
      return (Iterator<Object @Nullable []>) (Iterator<?>) iterator;
    }
    return new OneToTwoDimIterator(iterator);
  }

  private static boolean isObjectArrayRow(Type elementType) {
    if (elementType instanceof WildcardType) {
      // A wildcard such as ? extends Object[] has the type of its upper bound.
      return isObjectArrayRow(((WildcardType) elementType).getUpperBounds()[0]);
    }
    if (elementType instanceof Class) {
      Class<?> clazz = (Class<?>) elementType;
      return clazz.isArray() && !clazz.getComponentType().isPrimitive();
    }
    // A generic array type such as T[] is also an array of objects.
    return elementType instanceof GenericArrayType;
  }

  @Override
  public boolean hasNext() {
    return delegate.hasNext();
  }

  @Override
  public T next() {
    return delegate.next();
  }

  @Override
  public void remove() {
    delegate.remove();
  }

  @Override
  public void close() {
    if (closed || resource == null) {
      return;
    }
    closed = true;
    try {
      resource.close();
    } catch (VirtualMachineError | ThreadDeath fatal) {
      // The JVM can be in a bad state after such an error, so the error goes to the caller, and
      // stops the run.
      throw fatal;
    } catch (Throwable e) {
      // Any other failure from close only logs a warning, so that it does not change the result of
      // a test that used the rows. This includes an Error, such as an AssertionError
      // (GITHUB-3737). A close handler of a Stream cannot throw an InterruptedException. TestNG
      // does not clear the interrupt status that a close handler sets.
      Utils.warn("Failed to close the resource backing a data provider: " + e);
    }
  }
}
