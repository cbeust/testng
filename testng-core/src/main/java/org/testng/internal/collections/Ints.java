package org.testng.internal.collections;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/** Helper methods for {@code int} values. */
public final class Ints {

  private Ints() {}

  /**
   * Returns a new list that holds the values in the same order.
   *
   * @param ints the values.
   * @return the list.
   */
  public static List<Integer> asList(int... ints) {
    return Arrays.stream(ints).boxed().collect(Collectors.toList());
  }
}
