package test.methodselectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Arrays;
import java.util.Collections;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.TestNGException;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.xml.XmlClass;
import org.testng.xml.XmlMethodSelector;
import org.testng.xml.XmlScript;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;

public class ScriptSelectionTest {
  private static final String PROPERTY = "testng.script.selection.enabled";

  @DataProvider
  public Object[][] settings() {
    return new Object[][] {
      {null, null, false},
      {"false", null, false},
      {"true", null, true},
      {null, true, true},
      {null, false, false},
      {"false", true, true},
      {"true", false, false},
    };
  }

  @Test(dataProvider = "settings")
  public void scriptSelectionRequiresOptIn(String property, Boolean api, boolean enabled) {
    String previous = System.getProperty(PROPERTY);
    try {
      setProperty(property);
      TestNG testng = runner(true);
      if (api != null) {
        testng.setScriptSelectionEnabled(api);
      }
      if (enabled) {
        TestListenerAdapter listener = new TestListenerAdapter();
        testng.addListener(listener);
        testng.run();
        assertThat(listener.getPassedTests())
            .extracting(result -> result.getName())
            .containsExactly("test1");
      } else {
        assertThatThrownBy(testng::run)
            .isInstanceOf(TestNGException.class)
            .hasMessageContaining(PROPERTY)
            .hasMessageContaining("setScriptSelectionEnabled(true)");
      }
    } finally {
      setProperty(previous);
    }
  }

  @Test
  public void apiSettingDoesNotEnableAnotherInstance() {
    String previous = System.getProperty(PROPERTY);
    try {
      setProperty(null);
      TestNG enabled = runner(true);
      TestNG disabled = runner(true);
      enabled.setScriptSelectionEnabled(true);
      enabled.run();
      assertThatThrownBy(disabled::run)
          .isInstanceOf(TestNGException.class)
          .hasMessageContaining(PROPERTY);
    } finally {
      setProperty(previous);
    }
  }

  @Test
  public void nonScriptSelectionStillWorks() {
    TestNG testng = runner(false);
    testng.setScriptSelectionEnabled(false);
    testng.setGroups("test1");
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);
    testng.run();
    assertThat(listener.getPassedTests())
        .extracting(result -> result.getName())
        .containsExactly("test1");
  }

  @Test
  public void rejectsScriptAfterClassSelector() {
    String previous = System.getProperty(PROPERTY);
    try {
      setProperty(null);
      XmlSuite suite = new XmlSuite();
      suite.setName("suite");
      XmlTest test = new XmlTest(suite);
      test.setName("test");
      test.setXmlClasses(Collections.singletonList(new XmlClass(SampleTest.class)));
      XmlMethodSelector classSelector = new XmlMethodSelector();
      classSelector.setClassName("unused");
      XmlMethodSelector scriptSelector = new XmlMethodSelector();
      XmlScript script = new XmlScript();
      script.setLanguage("beanshell");
      script.setExpression("true");
      scriptSelector.setScript(script);
      test.setMethodSelectors(Arrays.asList(classSelector, scriptSelector));
      TestNG testng = new TestNG(false);
      testng.setXmlSuites(Collections.singletonList(suite));
      assertThatThrownBy(testng::run)
          .isInstanceOf(TestNGException.class)
          .hasMessageContaining(PROPERTY);
    } finally {
      setProperty(previous);
    }
  }

  @Test
  public void rejectsSuiteLevelScript() {
    String previous = System.getProperty(PROPERTY);
    try {
      setProperty(null);
      TestNG testng = new TestNG(false);
      testng.setTestSuites(Collections.singletonList("src/test/resources/xml/issue1668.xml"));
      assertThatThrownBy(testng::run)
          .isInstanceOf(TestNGException.class)
          .hasMessageContaining(PROPERTY);
    } finally {
      setProperty(previous);
    }
  }

  @Test
  public void rejectsChildSuiteScript() {
    XmlSuite parent = new XmlSuite();
    parent.setName("parent");
    XmlSuite child = new XmlSuite();
    child.setName("child");
    XmlScript script = new XmlScript();
    script.setLanguage("beanshell");
    script.setExpression("true");
    XmlMethodSelector selector = new XmlMethodSelector();
    selector.setScript(script);
    child.setMethodSelectors(Collections.singletonList(selector));
    parent.getChildSuites().add(child);
    TestNG testng = new TestNG(false);
    testng.setScriptSelectionEnabled(false);
    testng.setXmlSuites(Collections.singletonList(parent));
    assertThatThrownBy(testng::run)
        .isInstanceOf(TestNGException.class)
        .hasMessageContaining(PROPERTY);
  }

  private static TestNG runner(boolean scripted) {
    XmlSuite suite = new XmlSuite();
    suite.setName("suite");
    XmlTest test = new XmlTest(suite);
    test.setName("test");
    test.setXmlClasses(Collections.singletonList(new XmlClass(SampleTest.class)));
    if (scripted) {
      XmlScript script = new XmlScript();
      script.setLanguage("beanshell");
      script.setExpression("groups.containsKey(\"test1\")");
      test.setScript(script);
    }
    TestNG testng = new TestNG(false);
    testng.setXmlSuites(Collections.singletonList(suite));
    return testng;
  }

  private static void setProperty(String value) {
    if (value == null) {
      System.clearProperty(PROPERTY);
    } else {
      System.setProperty(PROPERTY, value);
    }
  }
}
