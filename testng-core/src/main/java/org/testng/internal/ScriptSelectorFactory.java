package org.testng.internal;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.ServiceLoader;
import javax.script.ScriptEngineFactory;
import org.testng.TestNGException;
import org.testng.xml.XmlScript;

/**
 * Creates the method selector for a {@code <script>} tag. It finds a script engine for the language
 * of the tag through {@link ServiceLoader}.
 */
public final class ScriptSelectorFactory {

  private static final Map<String, ScriptEngineFactory> ENGINE_FACTORIES = new HashMap<>();

  private ScriptSelectorFactory() {}

  /**
   * Returns a method selector that runs the expression of {@code script}.
   *
   * <p>The case of the language name does not count. The factory keeps each engine factory that it
   * finds. When it knows no engine for the language, it loads the engine factories again.
   *
   * @param script the {@code <script>} tag.
   * @return the selector.
   * @throws IllegalArgumentException when {@code script} or its language is {@code null}.
   * @throws TestNGException when no script engine is found for the language.
   */
  public static ScriptMethodSelector getScriptSelector(XmlScript script) {
    return getScriptSelector(script, RuntimeBehavior.isScriptSelectionEnabled());
  }

  /**
   * Returns a selector after checking the runner's script selection setting.
   *
   * @param script the script to run.
   * @param enabled whether the runner enabled script selection.
   * @return the selector.
   */
  public static ScriptMethodSelector getScriptSelector(XmlScript script, boolean enabled) {
    checkEnabled(enabled);
    if (script == null || script.getLanguage() == null) {
      throw new IllegalArgumentException("Language name must not be null");
    }

    String languageName = script.getLanguage().toLowerCase(Locale.ROOT);
    ScriptEngineFactory engineFactory = ENGINE_FACTORIES.get(languageName);
    if (engineFactory == null) {
      ServiceLoader<ScriptEngineFactory> loader = ServiceLoader.load(ScriptEngineFactory.class);
      for (ScriptEngineFactory factory : loader) {
        ENGINE_FACTORIES.put(factory.getLanguageName().toLowerCase(Locale.ROOT), factory);
      }

      engineFactory = ENGINE_FACTORIES.get(languageName);
    }

    if (engineFactory == null) {
      throw new TestNGException(
          "No engine found for language: "
              + script.getLanguage()
              + ". "
              + "Please check your dependencies and have a look at "
              + "https://github.com/cbeust/testng/wiki/Supported-script-engines");
    }

    return new ScriptMethodSelector(
        engineFactory.getScriptEngine(),
        Objects.requireNonNull(script.getExpression(), "the <script> tag carries no expression"));
  }

  /** Checks whether the runner enabled script-based method selection. */
  public static void checkEnabled(boolean enabled) {
    if (!enabled) {
      throw new TestNGException(
          "Script-based method selection is disabled. Set the "
              + RuntimeBehavior.SCRIPT_SELECTION_ENABLED
              + " system property to true or call TestNG.setScriptSelectionEnabled(true).");
    }
  }
}
