package org.testng.internal;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Supplier;
import org.testng.IMethodSelector;
import org.testng.IMethodSelectorContext;
import org.testng.ITestNGMethod;
import org.testng.xml.XmlTest;

/**
 * Holds the method selectors of one {@code <test>}. The {@code TestRunner} asks it which methods to
 * run, and it asks the selectors.
 */
public class RunInfo {

  private final List<MethodSelectorDescriptor> m_methodSelectors = new ArrayList<>();
  private final Supplier<XmlTest> xmlTest;

  /**
   * Creates the object with no method selectors.
   *
   * @param xmlTest gives the {@code <test>}. It is read at each call of {@link #getXmlTest()}.
   */
  public RunInfo(Supplier<XmlTest> xmlTest) {
    this.xmlTest = xmlTest;
  }

  /**
   * Returns the {@code <test>} that the supplier of the constructor gives now.
   *
   * @return the {@code <test>}.
   */
  public XmlTest getXmlTest() {
    return xmlTest.get();
  }

  /**
   * Adds a method selector. The selectors stay sorted by priority, the lowest first.
   *
   * @param selector the selector.
   * @param priority its priority.
   */
  public void addMethodSelector(IMethodSelector selector, int priority) {
    Utils.log("RunInfo", 3, "Adding method selector: " + selector + " priority: " + priority);
    m_methodSelectors.add(new MethodSelectorDescriptor(selector, priority));
    m_methodSelectors.sort(Comparator.comparingInt(MethodSelectorDescriptor::getPriority));
  }

  /**
   * Tells if {@code tm} runs. The selectors decide, in the order of their priorities.
   *
   * <ul>
   *   <li>When a selector has a negative priority, only the selectors with a negative priority run.
   *   <li>A selector can stop the search through the context. Then its answer is the result.
   *   <li>Otherwise the answer of the last selector that runs is the result.
   * </ul>
   *
   * @param tm the method.
   * @param isTestMethod {@code true} for a test method, {@code false} for a configuration method.
   * @return {@code true} when the method runs. {@code false} when there is no selector.
   */
  public boolean includeMethod(ITestNGMethod tm, boolean isTestMethod) {
    boolean foundNegative = false;
    IMethodSelectorContext context = new DefaultMethodSelectorContext();

    boolean result = false;
    for (MethodSelectorDescriptor mds : m_methodSelectors) {
      // The selectors are sorted, so the negative priorities come first. After a negative one,
      // stop at the first priority that is not negative.
      if (!foundNegative) {
        foundNegative = mds.getPriority() < 0;
      }
      if (foundNegative && mds.getPriority() >= 0) {
        break;
      }

      IMethodSelector md = mds.getMethodSelector();
      result = md.includeMethod(context, tm, isTestMethod);
      if (context.isStopped()) {
        return result;
      }

      // The selector did not stop the search. Ask the next one.
    }

    return result;
  }

  /**
   * Gives the test methods to each selector. See {@link IMethodSelector#setTestMethods(List)}.
   *
   * @param testMethods the test methods.
   */
  public void setTestMethods(List<ITestNGMethod> testMethods) {
    for (MethodSelectorDescriptor mds : m_methodSelectors) {
      mds.setTestMethods(testMethods);
    }
  }
}
