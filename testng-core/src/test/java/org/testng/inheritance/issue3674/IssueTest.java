package org.testng.inheritance.issue3674;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.testng.IInvokedMethod;
import org.testng.IInvokedMethodListener;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.TestNG;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.inheritance.samples.issue3674.AfterLeaf;
import org.testng.inheritance.samples.issue3674.Leaf;
import test.SimpleBaseTest;

public class IssueTest extends SimpleBaseTest {

  /**
   * Each sample is a hierarchy of three classes, and each class has 12 configuration methods of one
   * kind. TestNG sorts the configuration methods of a class hierarchy with a comparator. With this
   * many methods, a comparator that breaks the rules of {@code Comparator} makes the sort throw an
   * {@code IllegalArgumentException}.
   */
  @Test(description = "GITHUB-3674", dataProvider = "hierarchies")
  public void manyConfigurationMethodsRunInTheOrderOfTheClassHierarchy(
      Class<?> testClass, List<String> expected) {
    TestNG testng = create(testClass);
    DeclaringClasses listener = new DeclaringClasses();
    testng.addListener(listener);
    testng.run();

    assertThat(testng.getStatus()).isZero();
    assertThat(listener.entries).containsExactlyElementsOf(expected);
  }

  @DataProvider(name = "hierarchies")
  public Object[][] hierarchies() {
    return new Object[][] {
      {Leaf.class, Arrays.asList("before Base", "before Mid", "before Leaf", "test Leaf")},
      {
        AfterLeaf.class,
        Arrays.asList("test AfterLeaf", "after AfterLeaf", "after AfterMid", "after AfterBase")
      }
    };
  }

  /**
   * Records the kind and the declaring class of each method that runs. It records an entry once for
   * methods in a row that have the same kind and class.
   */
  public static class DeclaringClasses implements IInvokedMethodListener {

    private final List<String> entries = new ArrayList<>();

    @Override
    public void beforeInvocation(IInvokedMethod method, ITestResult testResult) {
      ITestNGMethod testMethod = method.getTestMethod();
      String kind;
      if (testMethod.isBeforeMethodConfiguration()) {
        kind = "before";
      } else if (testMethod.isAfterMethodConfiguration()) {
        kind = "after";
      } else {
        kind = "test";
      }
      String entry =
          kind + " " + testMethod.getConstructorOrMethod().getDeclaringClass().getSimpleName();
      if (entries.isEmpty() || !entries.get(entries.size() - 1).equals(entry)) {
        entries.add(entry);
      }
    }
  }
}
