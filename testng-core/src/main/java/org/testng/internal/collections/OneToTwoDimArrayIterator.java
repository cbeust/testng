package org.testng.internal.collections;

import java.util.Iterator;
import java.util.NoSuchElementException;

/**
 * An iterator that turns an array into data provider rows. Each element of the array becomes a row
 * with one value. TestNG uses it for a data provider that returns {@code Object[]} instead of
 * {@code Object[][]}.
 *
 * <p>The iterator does not support {@link #remove()}.
 */
public class OneToTwoDimArrayIterator implements Iterator<Object[]> {

  private final Object[] m_objects;
  private int m_count;

  /**
   * Creates an iterator over the elements of {@code objects}. The iterator reads the array as it
   * goes, and does not copy it.
   *
   * @param objects the values, one for each row.
   */
  public OneToTwoDimArrayIterator(Object[] objects) {
    m_objects = objects;
    m_count = 0;
  }

  @Override
  public boolean hasNext() {
    return m_count < m_objects.length;
  }

  @Override
  public Object[] next() {
    if (m_count >= m_objects.length) {
      throw new NoSuchElementException();
    }
    return new Object[] {m_objects[m_count++]};
  }

  @Override
  public void remove() {
    throw new UnsupportedOperationException("Remove operation is not supported on this iterator");
  }
}
