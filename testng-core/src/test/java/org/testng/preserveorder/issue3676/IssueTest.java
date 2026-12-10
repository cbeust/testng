package org.testng.preserveorder.issue3676;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.testng.ITestNGListener;
import org.testng.TestNG;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.preserveorder.samples.issue3676.GroupDependencySample;
import org.testng.preserveorder.samples.issue3676.OrderSample;
import org.testng.preserveorder.samples.issue3676.RepeatedIncludeSample;
import org.testng.xml.XmlClass;
import org.testng.xml.XmlInclude;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;
import test.InvokedMethodNameListener;
import test.SimpleBaseTest;

public class IssueTest extends SimpleBaseTest {

  /**
   * With {@code preserve-order}, the methods of a class run in the order of their {@code <include>}
   * tags. A method that only a regular expression selects follows the first tag that selects it.
   */
  @Test(description = "GITHUB-3676", dataProvider = "includes")
  public void methodsThatARegularExpressionSelectsFollowTheOrderOfTheTags(
      List<String> includes, List<String> expected) {
    XmlSuite suite = createXmlSuite("Suite");
    XmlTest test = createXmlTest(suite, "Test");
    test.setPreserveOrder(true);
    test.getXmlClasses().add(xmlClass(OrderSample.class, includes));

    assertThat(succeededMethods(suite)).containsExactlyElementsOf(expected);
  }

  @DataProvider(name = "includes")
  public Object[][] includes() {
    return new Object[][] {
      {Arrays.asList("z", "y", "m.*"), Arrays.asList("z", "y", "m1")},
      {Arrays.asList("z", ".*1", "y", "m.*"), Arrays.asList("z", "m1", "y")},
      // m1 follows the tag with its name, not the earlier m.* tag, as in TestClass.
      {Arrays.asList("z", "m.*", "y", "m1"), Arrays.asList("z", "y", "m1")}
    };
  }

  /**
   * The run includes the group of {@code a} and {@code c}, and the tags select {@code c}, then
   * {@code a}. TestNG adds {@code b} to the run, because {@code a} depends on its group. No tag
   * selects {@code b}, so it comes after {@code c} and {@code a}. It still runs before {@code a}.
   */
  @Test(description = "GITHUB-3676")
  public void aMethodThatNoTagSelectsKeepsTheOrderOfTheTags() {
    XmlSuite suite = createXmlSuite("Suite");
    XmlTest test = createXmlTest(suite, "Test");
    test.setPreserveOrder(true);
    test.addIncludedGroup("selected");
    test.getXmlClasses().add(xmlClass(GroupDependencySample.class, Arrays.asList("c", "a")));

    assertThat(succeededMethods(suite)).containsExactly("c", "b", "a");
  }

  /**
   * With {@code preserve-order}, each method of a class with more than one {@code <class>} tag runs
   * in the order of the tag that selects it. {@code TestClass} schedules each method with that tag.
   * The parser numbers the {@code <class>} tags, so the tags here have the numbers it would give.
   */
  @Test(description = "GITHUB-3676", dataProvider = "classTags")
  public void eachMethodFollowsTheClassTagThatSelectsIt(
      List<List<String>> classTags, List<String> expected) {
    XmlSuite suite = createXmlSuite("Suite");
    XmlTest test = createXmlTest(suite, "Test");
    test.setPreserveOrder(true);
    for (int i = 0; i < classTags.size(); i++) {
      test.getXmlClasses().add(xmlClass(OrderSample.class, i, classTags.get(i)));
    }

    assertThat(succeededMethods(suite)).containsExactlyElementsOf(expected);
  }

  @DataProvider(name = "classTags")
  public Object[][] classTags() {
    return new Object[][] {
      {
        Arrays.asList(
            Collections.singletonList("y"),
            Collections.singletonList("m1"),
            Collections.singletonList("z")),
        Arrays.asList("y", "m1", "z")
      },
      {
        Arrays.asList(Arrays.asList("z", "m1"), Collections.singletonList("y")),
        Arrays.asList("z", "m1", "y")
      }
    };
  }

  /**
   * With {@code preserve-order}, a method that two {@code <include>} tags name runs once for each
   * tag, in the order of the tags, with the parameters of each tag.
   */
  @Test(description = "GITHUB-3676")
  public void aRepeatedIncludeRunsInTheOrderOfEachTag() {
    XmlSuite suite = createXmlSuite("Suite");
    XmlTest test = createXmlTest(suite, "Test");
    test.setPreserveOrder(true);
    XmlClass xmlClass = xmlClass(RepeatedIncludeSample.class, Arrays.asList("f", "g", "f"));
    List<XmlInclude> includes = xmlClass.getIncludedMethods();
    includes.get(0).addParameter("id", "one");
    includes.get(1).addParameter("id", "two");
    includes.get(2).addParameter("id", "three");
    test.getXmlClasses().add(xmlClass);

    assertThat(succeededMethods(suite)).containsExactly("f(one)", "g(two)", "f(three)");
  }

  private static XmlClass xmlClass(Class<?> testClass, List<String> includes) {
    return xmlClass(testClass, 0, includes);
  }

  private static XmlClass xmlClass(Class<?> testClass, int index, List<String> includes) {
    XmlClass xmlClass = new XmlClass(testClass.getName(), index);
    for (int i = 0; i < includes.size(); i++) {
      xmlClass.getIncludedMethods().add(new XmlInclude(includes.get(i), i));
    }
    return xmlClass;
  }

  private static List<String> succeededMethods(XmlSuite suite) {
    TestNG testng = create();
    testng.setXmlSuites(Collections.singletonList(suite));
    InvokedMethodNameListener listener = new InvokedMethodNameListener();
    testng.addListener((ITestNGListener) listener);
    testng.run();
    assertThat(testng.getStatus()).isZero();
    return listener.getSucceedMethodNames();
  }
}
