package org.testng.preserveorder.issue3676;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.testng.ITestNGListener;
import org.testng.TestNG;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.preserveorder.samples.issue3676.OrderSample;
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
    XmlClass xmlClass = new XmlClass(OrderSample.class.getName());
    for (int i = 0; i < includes.size(); i++) {
      xmlClass.getIncludedMethods().add(new XmlInclude(includes.get(i), i));
    }
    test.getXmlClasses().add(xmlClass);
    TestNG testng = create();
    testng.setXmlSuites(Collections.singletonList(suite));
    InvokedMethodNameListener listener = new InvokedMethodNameListener();
    testng.addListener((ITestNGListener) listener);
    testng.run();

    assertThat(testng.getStatus()).isZero();
    assertThat(listener.getSucceedMethodNames()).containsExactlyElementsOf(expected);
  }

  @DataProvider(name = "includes")
  public Object[][] includes() {
    return new Object[][] {
      {Arrays.asList("z", "y", "m.*"), Arrays.asList("z", "y", "m1")},
      {Arrays.asList("z", ".*1", "y", "m.*"), Arrays.asList("z", "m1", "y")}
    };
  }
}
