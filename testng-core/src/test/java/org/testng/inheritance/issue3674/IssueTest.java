package org.testng.inheritance.issue3674;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.testng.IInvokedMethod;
import org.testng.IInvokedMethodListener;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.TestNG;
import org.testng.annotations.Test;
import org.testng.inheritance.samples.issue3674.AfterLeaf;
import org.testng.inheritance.samples.issue3674.ConfiguredSubclass;
import org.testng.inheritance.samples.issue3674.FirstSibling;
import org.testng.inheritance.samples.issue3674.Leaf;
import org.testng.inheritance.samples.issue3674.SecondSibling;
import test.SimpleBaseTest;

public class IssueTest extends SimpleBaseTest {

  /**
   * Each class of {@code Leaf extends Mid extends Base} has 12 {@code @BeforeMethod} methods. With
   * this many methods, a comparator that breaks the rules of {@code Comparator} makes the sort of
   * the configuration methods throw an {@code IllegalArgumentException}.
   */
  @Test(description = "GITHUB-3674")
  public void manyBeforeMethodsRunBaseClassFirst() {
    assertThat(invokedMethods(Leaf.class))
        .containsExactlyElementsOf(
            concat(
                Collections.nCopies(12, "before Base"),
                Collections.nCopies(12, "before Mid"),
                Collections.nCopies(12, "before Leaf"),
                Collections.singletonList("test Leaf")));
  }

  /**
   * Each class of {@code AfterLeaf extends AfterMid extends AfterBase} has 12 {@code @AfterMethod}
   * methods.
   */
  @Test(description = "GITHUB-3674")
  public void manyAfterMethodsRunChildClassFirst() {
    assertThat(invokedMethods(AfterLeaf.class))
        .containsExactlyElementsOf(
            concat(
                Collections.singletonList("test AfterLeaf"),
                Collections.nCopies(12, "after AfterLeaf"),
                Collections.nCopies(12, "after AfterMid"),
                Collections.nCopies(12, "after AfterBase")));
  }

  /**
   * TestNG sorts the {@code @BeforeTest} methods of all the classes of a {@code <test>} together,
   * and so the {@code @AfterTest} methods. Here two classes extend the same base class. The methods
   * of the two subclasses run in the order of the classes, both before and after the tests.
   */
  @Test(description = "GITHUB-3674")
  public void configurationMethodsOfSiblingClassesRunInTheOrderOfTheClassHierarchy() {
    assertThat(invokedMethods(FirstSibling.class, SecondSibling.class))
        .containsExactly(
            "before test SiblingBase",
            "before test FirstSibling",
            "before test SecondSibling",
            "test FirstSibling",
            "test SecondSibling",
            "after test FirstSibling",
            "after test SecondSibling",
            "after test SiblingBase");
  }

  /** Two interfaces declare configuration methods as default methods, above two classes. */
  @Test(description = "GITHUB-3674")
  public void configurationMethodsOfInterfacesRunInTheOrderOfTheTypeHierarchy() {
    assertThat(invokedMethods(ConfiguredSubclass.class))
        .containsExactly(
            "before BaseConfiguration",
            "before MidConfiguration",
            "before ConfiguredClass",
            "before ConfiguredSubclass",
            "test ConfiguredSubclass",
            "after ConfiguredSubclass",
            "after ConfiguredClass",
            "after MidConfiguration",
            "after BaseConfiguration");
  }

  private static List<String> invokedMethods(Class<?>... testClasses) {
    TestNG testng = create(testClasses);
    InvokedMethods listener = new InvokedMethods();
    testng.addListener(listener);
    testng.run();
    assertThat(testng.getStatus()).isZero();
    return listener.entries;
  }

  @SafeVarargs
  private static List<String> concat(List<String>... parts) {
    List<String> result = new ArrayList<>();
    for (List<String> part : parts) {
      result.addAll(part);
    }
    return result;
  }

  /** Records the kind and the declaring class of each method that runs. */
  public static class InvokedMethods implements IInvokedMethodListener {

    private final List<String> entries = new ArrayList<>();

    public List<String> entries() {
      return entries;
    }

    @Override
    public void beforeInvocation(IInvokedMethod method, ITestResult testResult) {
      ITestNGMethod testMethod = method.getTestMethod();
      String kind;
      if (testMethod.isBeforeMethodConfiguration()) {
        kind = "before";
      } else if (testMethod.isAfterMethodConfiguration()) {
        kind = "after";
      } else if (testMethod.isBeforeTestConfiguration()) {
        kind = "before test";
      } else if (testMethod.isAfterTestConfiguration()) {
        kind = "after test";
      } else {
        kind = "test";
      }
      entries.add(
          kind + " " + testMethod.getConstructorOrMethod().getDeclaringClass().getSimpleName());
    }
  }
}
