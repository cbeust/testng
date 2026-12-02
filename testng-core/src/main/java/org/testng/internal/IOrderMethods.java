package org.testng.internal;

import java.util.Comparator;
import org.testng.ITestNGMethod;

/** Gives a {@link Comparator} for {@link ITestNGMethod} methods. */
@FunctionalInterface
public interface IOrderMethods {

  /**
   * Returns the comparator.
   *
   * @return the comparator that orders the methods.
   */
  Comparator<ITestNGMethod> comparator();
}
