package org.testng.internal.collections;

import java.util.Iterator;

/**
 * An iterator that turns the elements of another iterator into data provider rows. Each element
 * becomes a row with one value. {@link ResourceAwareIterator} uses it when a data provider returns
 * an {@code Iterator} or a {@code Stream}, and the declared element type is not an array of
 * objects.
 *
 * <p>The iterator does not support {@link #remove()}.
 */
public class OneToTwoDimIterator implements Iterator<Object[]> {

  private final Iterator<Object> m_iterator;

  /**
   * Creates an iterator that reads its values from {@code iterator}. It reads one value for each
   * call to {@link #next()}.
   *
   * @param iterator the values, one for each row.
   */
  public OneToTwoDimIterator(Iterator<Object> iterator) {
    m_iterator = iterator;
  }

  @Override
  public boolean hasNext() {
    return m_iterator.hasNext();
  }

  @Override
  public Object[] next() {
    return new Object[] {m_iterator.next()};
  }

  @Override
  public void remove() {
    throw new UnsupportedOperationException("Remove operation is not supported on this iterator");
  }
}
