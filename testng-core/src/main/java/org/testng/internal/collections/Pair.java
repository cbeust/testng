package org.testng.internal.collections;

import org.jspecify.annotations.Nullable;
import org.testng.collections.Objects;

/**
 * Two values kept together. Either value can be null. Two pairs are equal when their first values
 * are equal and their second values are equal. Two null values are equal.
 *
 * @param <A> the type of the first value.
 * @param <B> the type of the second value.
 */
public final class Pair<A extends @Nullable Object, B extends @Nullable Object> {
  private final A first;
  private final B second;

  /**
   * Creates a pair of {@code first} and {@code second}.
   *
   * @param first the first value. It can be null.
   * @param second the second value. It can be null.
   */
  public Pair(A first, B second) {
    this.first = first;
    this.second = second;
  }

  /**
   * Returns the first value.
   *
   * @return the first value. It can be null.
   */
  public A first() {
    return first;
  }

  /**
   * Returns the second value.
   *
   * @return the second value. It can be null.
   */
  public B second() {
    return second;
  }

  @Override
  public int hashCode() {
    final int prime = 31;
    int result = 1;
    result = prime * result + (first == null ? 0 : first.hashCode());
    return prime * result + (second == null ? 0 : second.hashCode());
  }

  @Override
  public boolean equals(@Nullable Object obj) {
    if (this == obj) {
      return true;
    }
    if (obj == null) {
      return false;
    }
    if (getClass() != obj.getClass()) {
      return false;
    }
    final Pair other = (Pair) obj;
    if (first == null) {
      if (other.first != null) {
        return false;
      }
    } else if (!first.equals(other.first)) {
      return false;
    }
    if (second == null) {
      if (other.second != null) {
        return false;
      }
    } else if (!second.equals(other.second)) {
      return false;
    }
    return true;
  }

  /**
   * Creates a pair of {@code first} and {@code second}. It does the same as {@link #of(Object,
   * Object)}.
   *
   * @param first the first value. It can be null.
   * @param second the second value. It can be null.
   * @param <A> the type of the first value.
   * @param <B> the type of the second value.
   * @return a new pair.
   */
  public static <A extends @Nullable Object, B extends @Nullable Object> Pair<A, B> create(
      A first, B second) {
    return of(first, second);
  }

  /**
   * Creates a pair of {@code a} and {@code b}.
   *
   * @param a the first value. It can be null.
   * @param b the second value. It can be null.
   * @param <A> the type of the first value.
   * @param <B> the type of the second value.
   * @return a new pair.
   */
  public static <A extends @Nullable Object, B extends @Nullable Object> Pair<A, B> of(A a, B b) {
    return new Pair<>(a, b);
  }

  @Override
  public String toString() {
    return Objects.toStringHelper(getClass())
        .add("first", first())
        .add("second", second())
        .toString();
  }
}
