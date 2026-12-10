package org.testng.inheritance.issue3693;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import org.testng.IInvokedMethod;
import org.testng.IInvokedMethodListener;
import org.testng.ITestResult;
import org.testng.TestNG;
import org.testng.annotations.Test;
import org.testng.configuration.samples.ConfigurationOrder;
import org.testng.inheritance.issue3674.IssueTest.InvokedMethods;
import org.testng.inheritance.samples.issue3693.Diamond;
import org.testng.inheritance.samples.issue3693.Mixed;
import org.testng.inheritance.samples.issue3693.Overloaded;
import test.SimpleBaseTest;

public class IssueTest extends SimpleBaseTest {

  /**
   * {@code Mixed} extends a class and implements an interface, and all three declare configuration
   * methods. The class and the interface are not related, so the order of their methods is not
   * fixed. But both before methods run before the before method of {@code Mixed}, and both after
   * methods run after its after method.
   */
  @Test(description = "GITHUB-3693")
  public void configurationMethodsOfASuperclassAndAnInterfaceRunInTheOrderOfTheTypeHierarchy() {
    List<String> entries = invokedMethods(Mixed.class);
    assertThat(entries.subList(0, 2))
        .containsExactlyInAnyOrder("before MixedBase", "before MixedInterface");
    assertThat(entries.subList(2, 5)).containsExactly("before Mixed", "test Mixed", "after Mixed");
    assertThat(entries.subList(5, entries.size()))
        .containsExactlyInAnyOrder("after MixedBase", "after MixedInterface");
  }

  /**
   * {@code Diamond} implements two interfaces that extend the same interface, and all four declare
   * configuration methods.
   */
  @Test(description = "GITHUB-3693")
  public void configurationMethodsOfADiamondRunInTheOrderOfTheTypeHierarchy() {
    List<String> entries = invokedMethods(Diamond.class);
    assertThat(entries.get(0)).isEqualTo("before TopConfiguration");
    assertThat(entries.subList(1, 3))
        .containsExactlyInAnyOrder("before LeftConfiguration", "before RightConfiguration");
    assertThat(entries.subList(3, 6))
        .containsExactly("before Diamond", "test Diamond", "after Diamond");
    assertThat(entries.subList(6, 8))
        .containsExactlyInAnyOrder("after LeftConfiguration", "after RightConfiguration");
    assertThat(entries.subList(8, entries.size())).containsExactly("after TopConfiguration");
  }

  /**
   * A run finds the configuration methods in an order that comes from a hash, so the two tests
   * above check only one starting order. This sorts the methods of each kind from every starting
   * order.
   */
  @Test(description = "GITHUB-3693")
  public void theTypeHierarchyOrdersTheMethodsFromEveryStartingOrder()
      throws NoSuchMethodException {
    assertSortedInGroups(
        Mixed.class, List.of("beforeMixedBase", "beforeMixedInterface"), List.of("beforeMixed"));
    assertSortedInGroups(
        Mixed.class, List.of("afterMixed"), List.of("afterMixedBase", "afterMixedInterface"));
    assertSortedInGroups(
        Diamond.class,
        List.of("beforeTopConfiguration"),
        List.of("beforeLeftConfiguration", "beforeRightConfiguration"),
        List.of("beforeDiamond"));
    assertSortedInGroups(
        Diamond.class,
        List.of("afterDiamond"),
        List.of("afterLeftConfiguration", "afterRightConfiguration"),
        List.of("afterTopConfiguration"));
  }

  /**
   * A dependency names a method without its parameter types. The inheritance dependency of {@code
   * beforeOverloaded} on {@code setUp()} would also name {@code setUp(Method)}, which depends on
   * {@code beforeOverloaded}, and close a cycle. That dependency is left out, so the run keeps the
   * explicit one: {@code setUp(Method)} runs after {@code beforeOverloaded}. The cost is that
   * {@code setUp()} gets no order relative to {@code beforeOverloaded}.
   */
  @Test(description = "GITHUB-3693")
  public void anInheritanceDependencyThatAnOverloadWouldTurnIntoACycleIsLeftOut()
      throws NoSuchMethodException {
    TestNG testng = create(Overloaded.class);
    List<String> invoked = new ArrayList<>();
    testng.addListener(
        new IInvokedMethodListener() {
          @Override
          public void beforeInvocation(IInvokedMethod method, ITestResult testResult) {
            invoked.add(signature(method.getTestMethod().getConstructorOrMethod().getMethod()));
          }
        });
    testng.run();
    assertThat(testng.getStatus()).isZero();
    assertInOrder(invoked);

    List<Method> methods =
        List.of(
            Overloaded.class.getMethod("setUp"),
            Overloaded.class.getMethod("setUp", Method.class),
            Overloaded.class.getMethod("beforeOverloadedInterface"),
            Overloaded.class.getMethod("beforeOverloaded"));
    for (List<Method> startingOrder : ConfigurationOrder.allOrdersOf(methods)) {
      List<String> sorted = new ArrayList<>();
      for (Method method : ConfigurationOrder.sortedMethodsFrom(startingOrder)) {
        sorted.add(signature(method));
      }
      assertThat(sorted).describedAs("found as %s", startingOrder).hasSize(4);
      assertInOrder(sorted);
    }
  }

  private static void assertInOrder(List<String> methods) {
    assertThat(methods).containsSubsequence("beforeOverloadedInterface()", "beforeOverloaded()");
    assertThat(methods).containsSubsequence("beforeOverloaded()", "setUp(Method)");
  }

  private static String signature(Method method) {
    return method.getParameterCount() == 0
        ? method.getName() + "()"
        : method.getName() + "(Method)";
  }

  /**
   * Sorts the configuration methods of the given groups from every starting order. Each group must
   * come after the groups before it. The methods of one group can come in any order.
   */
  @SafeVarargs
  private static void assertSortedInGroups(Class<?> testClass, List<String>... groups)
      throws NoSuchMethodException {
    List<String> names = new ArrayList<>();
    for (List<String> group : groups) {
      names.addAll(group);
    }
    for (List<String> startingOrder : ConfigurationOrder.allOrdersOf(names)) {
      List<String> sorted = ConfigurationOrder.sortedFrom(testClass, startingOrder);
      assertThat(sorted).describedAs("found as %s", startingOrder).hasSameSizeAs(names);
      int start = 0;
      for (List<String> group : groups) {
        assertThat(sorted.subList(start, start + group.size()))
            .describedAs("%s, found as %s", sorted, startingOrder)
            .containsExactlyInAnyOrderElementsOf(group);
        start += group.size();
      }
    }
  }

  private static List<String> invokedMethods(Class<?> testClass) {
    TestNG testng = create(testClass);
    InvokedMethods listener = new InvokedMethods();
    testng.addListener(listener);
    testng.run();
    assertThat(testng.getStatus()).isZero();
    return listener.entries();
  }
}
