package org.testng.internal;

import java.util.Comparator;
import org.testng.ITestNGMethod;

/**
 * Sorts test methods by these keys, in this order:
 *
 * <ol>
 *   <li>The intercepted priority. With a user method interceptor, it is the position of the method
 *       in the list that the interceptors return.
 *   <li>The priority.
 *   <li>The name of the method.
 * </ol>
 *
 * <p>Two methods of different classes with the same name and priorities compare as equal.
 */
public class TestMethodComparator implements Comparator<ITestNGMethod> {

  @Override
  public int compare(ITestNGMethod o1, ITestNGMethod o2) {
    return compareStatic(o1, o2);
  }

  /**
   * Compares two methods, as {@link #compare(ITestNGMethod, ITestNGMethod)} does.
   *
   * @param o1 the first method.
   * @param o2 the second method.
   * @return a negative number when {@code o1} comes first, a positive number when it comes last,
   *     and zero when the two are equal.
   */
  public static int compareStatic(ITestNGMethod o1, ITestNGMethod o2) {
    int prePriDiff = Integer.compare(o1.getInterceptedPriority(), o2.getInterceptedPriority());
    if (prePriDiff != 0) {
      return prePriDiff;
    }

    int priDiff = Integer.compare(o1.getPriority(), o2.getPriority());
    if (priDiff != 0) {
      return priDiff;
    }

    return o1.getMethodName().compareTo(o2.getMethodName());
  }
}
