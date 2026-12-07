package org.testng.internal;

import java.util.List;
import org.testng.IMethodSelector;
import org.testng.ITestNGMethod;

/**
 * A method selector, together with its priority. {@link RunInfo} asks the selectors in the order of
 * their priorities, the lowest first.
 */
public class MethodSelectorDescriptor implements Comparable<MethodSelectorDescriptor> {

  private final IMethodSelector m_methodSelector;
  private final int m_priority;

  /**
   * Returns the priority of the selector.
   *
   * @return the priority.
   */
  public int getPriority() {
    return m_priority;
  }

  /**
   * Returns the selector.
   *
   * @return the selector.
   */
  public IMethodSelector getMethodSelector() {
    return m_methodSelector;
  }

  /**
   * Creates the object.
   *
   * @param selector the selector.
   * @param priority the priority of the selector.
   */
  public MethodSelectorDescriptor(IMethodSelector selector, int priority) {
    m_methodSelector = selector;
    m_priority = priority;
  }

  @Override
  public int compareTo(MethodSelectorDescriptor other) {
    return m_priority - other.m_priority;
  }

  /**
   * Gives the test methods to the selector. See {@link IMethodSelector#setTestMethods(List)}.
   *
   * @param testMethods the test methods.
   */
  public void setTestMethods(List<ITestNGMethod> testMethods) {
    m_methodSelector.setTestMethods(testMethods);
  }
}
