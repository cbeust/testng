package test.methodselectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import java.io.IOException;
import java.lang.reflect.Field;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javax.script.ScriptEngine;
import javax.script.ScriptEngineFactory;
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
  public void classBasedSelectorWorksWhenScriptingIsDisabled() {
    TestNG testng = runner(false);
    testng.setScriptSelectionEnabled(false);
    testng.addMethodSelector(Test2MethodSelector.class.getName(), -1);
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);
    testng.run();
    assertThat(listener.getPassedTests())
        .extracting(result -> result.getName())
        .containsExactly("test2");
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
      assertThat(listener.getPassedTests())
          .extracting(result -> result.getName())
          .containsExactly("test1");
    } else {
      assertThatThrownBy(testng::run)
          .isInstanceOf(TestNGException.class)
          .hasMessageContaining(PROPERTY);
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
    assertThatThrownBy(testng::run)
        .isInstanceOf(TestNGException.class)
        .hasMessageContaining(PROPERTY);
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
        assertThat(listener.getPassedTests())
            .extracting(result -> result.getName())
            .containsExactly("test1");
      } else {
        assertThatThrownBy(testng::run)
            .isInstanceOf(TestNGException.class)
            .hasMessageContaining(PROPERTY);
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
      assertThat(listener.getPassedTests())
          .extracting(result -> result.getName())
          .containsExactly("test1");
    } else {
      assertThatThrownBy(testng::run)
          .isInstanceOf(TestNGException.class)
          .hasMessageContaining(PROPERTY);
    }
  }

  @Test
  public void propertyIsResolvedAgainForNextExecution() {
    String previous = System.getProperty(PROPERTY);
    try {
      setProperty("false");
      TestNG testng = runner(true);
      assertThatThrownBy(testng::run).isInstanceOf(TestNGException.class);
      setProperty("true");
      TestListenerAdapter listener = new TestListenerAdapter();
      testng.addListener(listener);
      testng.run();
      assertThat(listener.getPassedTests())
          .extracting(result -> result.getName())
          .containsExactly("test1");
    } finally {
      setProperty(previous);
    }
  }

  @Test
  public void disabledSelectionDoesNotInitializeAnEngine() throws Exception {
    String previous = System.getProperty(PROPERTY);
    Field field = ScriptSelectorFactory.class.getDeclaredField("ENGINE_FACTORIES");
    field.setAccessible(true);
    @SuppressWarnings("unchecked")
    Map<String, ScriptEngineFactory> factories = (Map<String, ScriptEngineFactory>) field.get(null);
    String language = "testng-counting-engine";
    Thread thread = Thread.currentThread();
    ClassLoader original = thread.getContextClassLoader();
    Path service = Files.createTempFile("testng-script-engine", ".service");
    ScriptEngineFactory previousFactory = factories.remove(language);
    try {
      Files.write(
          service,
          Collections.singletonList(CountingEngineFactory.class.getName()),
          StandardCharsets.UTF_8);
      URL serviceUrl = service.toUri().toURL();
      thread.setContextClassLoader(
          new ClassLoader(original) {
            @Override
            public Enumeration<URL> getResources(String name) throws IOException {
              if (name.equals("META-INF/services/javax.script.ScriptEngineFactory")) {
                return Collections.enumeration(Collections.singletonList(serviceUrl));
              }
              return super.getResources(name);
            }
          });
      setProperty("false");
      CountingEngineFactory.engines = 0;
      XmlScript script = script();
      script.setLanguage(language);
      org.testng.internal.XmlMethodSelector selector = new org.testng.internal.XmlMethodSelector();
      assertThatThrownBy(() -> selector.setScript(script)).isInstanceOf(TestNGException.class);
      assertThatThrownBy(() -> selector.setScript(script, false))
          .isInstanceOf(TestNGException.class);
      assertThatThrownBy(() -> ScriptSelectorFactory.getScriptSelector(script))
          .isInstanceOf(TestNGException.class);
      assertThatThrownBy(() -> ScriptSelectorFactory.getScriptSelector(script, false))
          .isInstanceOf(TestNGException.class);
      TestNG testng = runner(false);
      testng.setScriptSelectionEnabled(false);
      testng.addListener(alter(suites -> suites.get(0).getTests().get(0).setScript(script)));
      assertThatThrownBy(testng::run).isInstanceOf(TestNGException.class);
      assertThat(CountingEngineFactory.engines).isZero();
      selector.setScript(script, true);
      assertThat(CountingEngineFactory.engines).isEqualTo(1);
    } finally {
      if (previousFactory == null) {
        factories.remove(language);
      } else {
        factories.put(language, previousFactory);
      }
      thread.setContextClassLoader(original);
      setProperty(previous);
      Files.deleteIfExists(service);
    }
    assertThat(factories.get(language)).isSameAs(previousFactory);
  }

  public static class CountingEngineFactory implements ScriptEngineFactory {
    static int engines;

    @Override
    public String getEngineName() {
      return "testng-counting-engine";
    }

    @Override
    public String getEngineVersion() {
      return "1";
    }

    @Override
    public List<String> getExtensions() {
      return Collections.emptyList();
    }

    @Override
    public List<String> getMimeTypes() {
      return Collections.emptyList();
    }

    @Override
    public List<String> getNames() {
      return Collections.singletonList(getEngineName());
    }

    @Override
    public String getLanguageName() {
      return getEngineName();
    }

    @Override
    public String getLanguageVersion() {
      return "1";
    }

    @Override
    public Object getParameter(String key) {
      return null;
    }

    @Override
    public String getMethodCallSyntax(String obj, String method, String... args) {
      return "";
    }

    @Override
    public String getOutputStatement(String toDisplay) {
      return "";
    }

    @Override
    public String getProgram(String... statements) {
      return "";
    }

    @Override
    public ScriptEngine getScriptEngine() {
      engines++;
      return mock(ScriptEngine.class);
    }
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
