package org.testng.internal;

import java.util.Iterator;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.testng.ITestNGMethod;
import org.testng.TestNGException;

/**
 * Hides the data provider rows that {@code indices} leaves out. It returns {@code null} for such a
 * row, and does not skip it, so that the place of each row stays the same. The readers of this
 * iterator treat a {@code null} row in different ways:
 *
 * <ul>
 *   <li>{@code MethodRunner.runInSequence} and {@code runInParallel} count it in {@code
 *       parametersIndex}. So an index in a report, or in a run again, uses the numbering of the
 *       data provider. That is why the {@code null} row exists.
 *   <li>{@code TestInvoker} drops it, when it reports a data-driven method as skipped. When none of
 *       the rows stays, {@code TestInvoker} reports the method as it reports an empty data
 *       provider.
 *   <li>{@code FactoryMethod} drops it too, on purpose. So {@code @Factory(indices = ...)} counts
 *       only the rows that stayed, not all the rows. {@code
 *       test.dataprovider.IndicesTest.testIndicesFactory} tests this.
 *   <li>{@code TestInvoker.retryFailed} neither counts nor drops it. It walks to the index of the
 *       retry. When that row was left out, it keeps the values that the retry started with.
 * </ul>
 */
class FilteredParameters implements Iterator<Object @Nullable []> {

  private int index = 0;
  private boolean hasWarn = false;
  private final Iterator<Object @Nullable []> parameters;
  private final ITestNGMethod testMethod;
  private final String dataProviderName;
  private final List<Integer> indices;

  /**
   * Creates the iterator.
   *
   * @param parameters the rows of the data provider.
   * @param testMethod the test method that the rows are for.
   * @param dataProviderName the name of the data provider, for the warning about an empty one.
   * @param indices the places of the rows to keep, or an empty list to keep all of them.
   */
  public FilteredParameters(
      Iterator<Object @Nullable []> parameters,
      ITestNGMethod testMethod,
      String dataProviderName,
      List<Integer> indices) {
    this.parameters = parameters;
    this.testMethod = testMethod;
    this.dataProviderName = dataProviderName;
    this.indices = indices;
  }

  @Override
  public boolean hasNext() {
    if (index == 0 && !parameters.hasNext() && !hasWarn) {
      hasWarn = true;
      String msg =
          String.format(
              "The test method '%s' will be skipped since its "
                  + "data provider '%s' "
                  + "returned an empty array or iterator. ",
              testMethod.getQualifiedName(), dataProviderName);
      Utils.warn(msg);
    }
    return parameters.hasNext();
  }

  @Override
  public Object @Nullable [] next() {
    testMethod.setParameterInvocationCount(index);
    Object @Nullable [] next = parameters.next();
    if (next == null) {
      throw new TestNGException("Parameters must not be null");
    }
    if (!indices.isEmpty() && !indices.contains(index)) {
      // Hide the row, but keep its place.
      next = null;
    }
    index++;
    return next;
  }
}
