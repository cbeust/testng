package org.testng.inheritance.issue3693;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.testng.TestNG;
import org.testng.annotations.Test;
import org.testng.configuration.samples.ConfigurationOrder;
import org.testng.inheritance.issue3674.IssueTest.InvokedMethods;
import org.testng.inheritance.samples.issue3693.Diamond;
import org.testng.inheritance.samples.issue3693.Mixed;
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
