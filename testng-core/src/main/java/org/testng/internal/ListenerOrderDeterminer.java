package org.testng.internal;

import static org.testng.ListenerComparator.sort;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.testng.ITestNGListener;
import org.testng.ListenerComparator;
import org.testng.collections.Lists;
import org.testng.internal.collections.Pair;

/**
 * Puts the listeners in the order in which TestNG calls them.
 *
 * <p>TestNG calls the listeners of the user first, and the preferential listeners last, for the
 * "before" events and for the "after" events. A preferential listener is, for example, the listener
 * of an IDE (integrated development environment). A listener of the user can change the state of
 * TestNG objects, for example an {@link org.testng.ITestResult}. The preferential listener comes
 * last, so it sees those changes, and the IDE shows the same results as TestNG.
 *
 * <p>A listener is preferential when the name of its package contains one of the names in the
 * system property {@code testng.preferential.listeners.package}. The property holds names separated
 * by commas, with no spaces. The default is {@code com.intellij.rt.*}. TestNG removes each {@code
 * .*} before it compares the names. TestNG reads the property once, when it loads this class.
 */
public final class ListenerOrderDeterminer {

  private ListenerOrderDeterminer() {
    // A class of static methods only. Nobody creates an instance.
  }

  private static final List<String> PREFERENTIAL_PACKAGES =
      RuntimeBehavior.getPreferentialListeners().stream()
          .map(each -> each.replaceAll("\\Q.*\\E", ""))
          .collect(Collectors.toList());

  private static final Predicate<Class<?>> SHOULD_ADD_AT_END =
      clazz ->
          PREFERENTIAL_PACKAGES.stream()
              .anyMatch(each -> clazz.getPackage().getName().contains(each));

  /**
   * Sorts the listeners with {@code comparator}, then moves the preferential listeners to the end.
   *
   * @param original the listeners. The result leaves out each {@code null} element. The sort runs
   *     first, so a non-null {@code comparator} can receive a {@code null} element.
   * @param comparator the comparator, or {@code null} to keep the order of {@code original}.
   * @return a new list: the listeners of the user, then the preferential listeners.
   */
  public static <T extends ITestNGListener> List<T> order(
      Collection<T> original, @Nullable ListenerComparator comparator) {
    original = sort(original, comparator);
    Pair<List<T>, List<T>> ordered = arrange(original);
    List<T> ideListeners = ordered.first();
    List<T> regularListeners = ordered.second();
    return Lists.merge(regularListeners, ideListeners);
  }

  /**
   * Sorts the listeners with {@code comparator}, then reverses them, but keeps the preferential
   * listeners at the end.
   *
   * @param original the listeners. The result leaves out each {@code null} element. The sort runs
   *     first, so a non-null {@code comparator} can receive a {@code null} element.
   * @param comparator the comparator, or {@code null} to keep the order of {@code original}.
   * @return a new list: the listeners of the user in reverse order, then the preferential listeners
   *     in reverse order.
   */
  public static <T extends ITestNGListener> List<T> reversedOrder(
      Collection<T> original, @Nullable ListenerComparator comparator) {
    original = sort(original, comparator);
    Pair<List<T>, List<T>> ordered = arrange(original);
    List<T> preferentialListeners = ordered.first();
    List<T> regularListeners = ordered.second();
    Collections.reverse(regularListeners);
    Collections.reverse(preferentialListeners);
    return Lists.merge(regularListeners, preferentialListeners);
  }

  private static <T> Pair<List<T>, List<T>> arrange(Collection<T> original) {
    List<T> preferentialListeners = new ArrayList<>();
    List<T> regularListeners = new ArrayList<>();
    original.stream()
        .filter(Objects::nonNull)
        .forEach(
            each -> {
              if (SHOULD_ADD_AT_END.test(each.getClass())) {
                preferentialListeners.add(each);
              } else {
                regularListeners.add(each);
              }
            });
    return new Pair<>(preferentialListeners, regularListeners);
  }
}
