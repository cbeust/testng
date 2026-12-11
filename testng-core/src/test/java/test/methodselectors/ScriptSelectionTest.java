package test.methodselectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.URL;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import org.testng.IAlterSuiteListener;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.TestNGException;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.internal.RuntimeBehavior;
import org.testng.internal.ScriptSelectorFactory;
import org.testng.xml.XmlClass;
import org.testng.xml.XmlMethodSelector;
import org.testng.xml.XmlScript;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;

public class ScriptSelectionTest {
  private static final String PROPERTY = RuntimeBehavior.SCRIPT_SELECTION_ENABLED;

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

  private static void runAndAssertPassed(TestNG testng, String method) {
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);
    testng.run();
    assertPassed(listener, method);
  }

  private static void assertPassed(TestListenerAdapter listener, String method) {
    assertThat(listener.getPassedTests())
        .extracting(result -> result.getName())
        .containsExactly(method);
  }

  private static void assertScriptSelectionRejected(TestNG testng) {
    assertThatThrownBy(testng::run)
        .isInstanceOf(TestNGException.class)
        .hasMessageContaining(PROPERTY)
        .hasMessageContaining("setScriptSelectionEnabled(true)");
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
        runAndAssertPassed(testng, "test1");
      } else {
        assertScriptSelectionRejected(testng);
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
      runAndAssertPassed(enabled, "test1");
      assertScriptSelectionRejected(disabled);
    } finally {
      setProperty(previous);
    }
  }

  @Test
  public void nonScriptSelectionStillWorks() {
    TestNG testng = runner(false);
    testng.setScriptSelectionEnabled(false);
    testng.setGroups("test1");
    runAndAssertPassed(testng, "test1");
  }

  @Test
  public void classBasedSelectorWorksWhenScriptingIsDisabled() {
    TestNG testng = runner(false);
    testng.setScriptSelectionEnabled(false);
    testng.addMethodSelector(Test2MethodSelector.class.getName(), -1);
    runAndAssertPassed(testng, "test2");
  }

  @Test(dataProvider = "alteredScriptSettings")
  public void scriptAddedByAlterSuiteListenerRequiresOptIn(boolean enabled) {
    TestNG testng = runner(false);
    testng.setScriptSelectionEnabled(enabled);
    testng.addListener(alter(suites -> suites.get(0).getTests().get(0).setScript(script())));
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);
    if (enabled) {
      testng.run();
      assertPassed(listener, "test1");
    } else {
      assertScriptSelectionRejected(testng);
      assertThat(listener.getPassedTests()).isEmpty();
    }
  }

  @Test
  public void suiteScriptAddedByAlterSuiteListenerIsRejectedWhenDisabled() {
    TestNG testng = runner(false);
    testng.setScriptSelectionEnabled(false);
    testng.addListener(
        alter(
            suites -> {
              XmlMethodSelector selector = new XmlMethodSelector();
              selector.setScript(script());
              suites.get(0).setMethodSelectors(Collections.singletonList(selector));
            }));
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);
    assertScriptSelectionRejected(testng);
    assertThat(listener.getPassedTests()).isEmpty();
  }

  @DataProvider
  public Object[][] alteredScriptSettings() {
    return new Object[][] {{false}, {true}};
  }

  @Test(dataProvider = "alteredScriptSettings")
  public void propertyIsCapturedBeforeSuiteAlteration(boolean enabled) {
    String previous = System.getProperty(PROPERTY);
    try {
      setProperty(Boolean.toString(enabled));
      TestNG testng = runner(true);
      testng.addListener(alter(suites -> setProperty(Boolean.toString(!enabled))));
      TestListenerAdapter listener = new TestListenerAdapter();
      testng.addListener(listener);
      if (enabled) {
        testng.run();
        assertPassed(listener, "test1");
      } else {
        assertScriptSelectionRejected(testng);
      }
    } finally {
      setProperty(previous);
    }
  }

  @Test(dataProvider = "alteredScriptSettings")
  public void apiSettingIsCapturedBeforeSuiteAlteration(boolean enabled) {
    TestNG testng = runner(true);
    testng.setScriptSelectionEnabled(enabled);
    testng.addListener(alter(suites -> testng.setScriptSelectionEnabled(!enabled)));
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);
    if (enabled) {
      testng.run();
      assertPassed(listener, "test1");
    } else {
      assertScriptSelectionRejected(testng);
    }
  }

  @Test
  public void propertyIsResolvedAgainForNextExecution() {
    String previous = System.getProperty(PROPERTY);
    try {
      setProperty("false");
      TestNG testng = runner(true);
      assertScriptSelectionRejected(testng);
      setProperty("true");
      TestListenerAdapter listener = new TestListenerAdapter();
      testng.addListener(listener);
      testng.run();
      assertPassed(listener, "test1");
    } finally {
      setProperty(previous);
    }

    String localPrevious = System.getProperty(PROPERTY);
    try {
      setProperty("false");
      TestNG local = runner(true);
      assertThatThrownBy(local::runSuitesLocally)
          .isInstanceOf(TestNGException.class)
          .hasMessageContaining(PROPERTY);
      setProperty("true");
      TestListenerAdapter listener = new TestListenerAdapter();
      local.addListener(listener);
      local.runSuitesLocally();
      assertPassed(listener, "test1");
    } finally {
      setProperty(localPrevious);
    }
  }

  @Test
  public void disabledSelectionDoesNotDiscoverAnEngine() throws IOException {
    String previous = System.getProperty(PROPERTY);
    Thread thread = Thread.currentThread();
    ClassLoader original = thread.getContextClassLoader();
    AtomicInteger discoveries = new AtomicInteger();
    try {
      thread.setContextClassLoader(
          new ClassLoader(original) {
            @Override
            public Enumeration<URL> getResources(String name) throws IOException {
              if (name.equals("META-INF/services/javax.script.ScriptEngineFactory")) {
                discoveries.incrementAndGet();
              }
              return super.getResources(name);
            }
          });
      setProperty("false");
      XmlScript script = script();
      script.setLanguage("testng-script-selection-probe");
      org.testng.internal.XmlMethodSelector selector = new org.testng.internal.XmlMethodSelector();
      assertThatThrownBy(() -> selector.setScript(script))
          .isInstanceOf(TestNGException.class)
          .hasMessageContaining(PROPERTY);
      assertThatThrownBy(() -> selector.setScript(script, false))
          .isInstanceOf(TestNGException.class)
          .hasMessageContaining(PROPERTY);
      assertThatThrownBy(() -> ScriptSelectorFactory.getScriptSelector(script))
          .isInstanceOf(TestNGException.class)
          .hasMessageContaining(PROPERTY);
      assertThatThrownBy(() -> ScriptSelectorFactory.getScriptSelector(script, false))
          .isInstanceOf(TestNGException.class)
          .hasMessageContaining(PROPERTY);
      TestNG testng = runner(false);
      testng.setScriptSelectionEnabled(false);
      testng.addListener(alter(suites -> suites.get(0).getTests().get(0).setScript(script)));
      assertScriptSelectionRejected(testng);
      assertThat(discoveries.get()).isZero();

      assertThatThrownBy(() -> ScriptSelectorFactory.getScriptSelector(script, true))
          .isInstanceOf(TestNGException.class)
          .hasMessageContaining("No engine found");
      assertThat(discoveries.get()).isPositive();
    } finally {
      thread.setContextClassLoader(original);
      setProperty(previous);
    }
  }

  @Test
  public void rejectsScriptWhenEngineIsAlreadyAvailable() {
    XmlScript script = script();
    script.setLanguage("beanshell");
    assertThat(ScriptSelectorFactory.getScriptSelector(script, true)).isNotNull();
    assertThatThrownBy(() -> ScriptSelectorFactory.getScriptSelector(script, false))
        .isInstanceOf(TestNGException.class)
        .hasMessageContaining(PROPERTY);
    org.testng.internal.XmlMethodSelector selector = new org.testng.internal.XmlMethodSelector();
    assertThatThrownBy(() -> selector.setScript(script, false))
        .isInstanceOf(TestNGException.class)
        .hasMessageContaining(PROPERTY);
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
      assertScriptSelectionRejected(testng);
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
      assertScriptSelectionRejected(testng);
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
    assertScriptSelectionRejected(testng);
  }

  private static TestNG runner(boolean scripted) {
    XmlSuite suite = new XmlSuite();
    suite.setName("suite");
    XmlTest test = new XmlTest(suite);
    test.setName("test");
    test.setXmlClasses(Collections.singletonList(new XmlClass(SampleTest.class)));
    if (scripted) {
      test.setScript(script());
    }
    TestNG testng = new TestNG(false);
    testng.setXmlSuites(Collections.singletonList(suite));
    return testng;
  }

  private static IAlterSuiteListener alter(Consumer<List<XmlSuite>> action) {
    return new IAlterSuiteListener() {
      @Override
      public void alter(List<XmlSuite> suites) {
        action.accept(suites);
      }
    };
  }

  private static XmlScript script() {
    XmlScript script = new XmlScript();
    script.setLanguage("beanshell");
    script.setExpression("groups.containsKey(\"test1\")");
    return script;
  }

  private static void setProperty(String value) {
    if (value == null) {
      System.clearProperty(PROPERTY);
    } else {
      System.setProperty(PROPERTY, value);
    }
  }
}
