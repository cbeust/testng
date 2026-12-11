package org.testng.internal;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.testng.IFactoryInstance;
import org.testng.IMethodSelector;
import org.testng.IMethodSelectorContext;
import org.testng.ITestNGMethod;
import org.testng.collections.ListMultiMap;
import org.testng.collections.Maps;
import org.testng.internal.reflect.ReflectionHelper;
import org.testng.xml.XmlClass;
import org.testng.xml.XmlInclude;
import org.testng.xml.XmlScript;

/**
 * The default method selector. It decides which methods run, from the groups, the {@code <include>}
 * and {@code <exclude>} tags, and the script of a {@code <test>}.
 */
// TODO: The maps of included and excluded groups hold each group name as both key and value. A set
// would do.
public class XmlMethodSelector implements IMethodSelector {

  private static final String QUOTED_DOLLAR = Matcher.quoteReplacement("\\$");

  // The <include> tags, by the class name and the include name. init() adds the methods that the
  // included groups depend on.
  private final ListMultiMap<String, XmlInclude> m_includedMethods = Maps.newListMultiMap();
  private final Map<String, String> m_logged = new HashMap<>();

  // Groups included and excluded for this run
  private Map<String, String> m_includedGroups = new HashMap<>();
  private Map<String, String> m_excludedGroups = new HashMap<>();
  private List<XmlClass> m_classes = Collections.emptyList();
  private @Nullable ScriptMethodSelector scriptSelector;
  private boolean m_isInitialized = false;
  private List<ITestNGMethod> m_testMethods = Collections.emptyList();

  // Whether the group rules also apply to a test method that an <include> tag names.
  private boolean m_overrideIncludedMethods = false;

  @Override
  public boolean includeMethod(
      @Nullable IMethodSelectorContext context, ITestNGMethod tm, boolean isTestMethod) {

    if (!m_isInitialized) {
      m_isInitialized = true;
      init(context);
    }

    boolean included =
        scriptSelector != null
            ? scriptSelector.includeMethodFromExpression(tm)
            : includeMethodFromIncludeExclude(tm, isTestMethod);
    // Apply the factory-instances filter after both kinds of selection. The factory instance of a
    // method is unrelated to how the selector picked it. FailedReporter copies the script of the
    // source suite into the suite that it writes. A filter on the include and exclude path alone
    // would not apply to that suite, and that suite is the main user of the attribute.
    return included && matchesFactoryInstances(tm, includedMethodsFor(tm));
  }

  /**
   * Returns the &lt;include&gt; tags that name this method. The key is the name of the test class
   * and the method, or the canonical name when the method has no test class. Only a tag whose name
   * is the exact method name matches. A regexp name does not.
   *
   * @return the tags, empty when none match.
   */
  private List<XmlInclude> includedMethodsFor(ITestNGMethod tm) {
    return m_includedMethods.get(includedMethodKey(tm));
  }

  private static String includedMethodKey(ITestNGMethod tm) {
    return tm.getTestClass() != null
        ? makeMethodName(
            tm.getTestClass().getRealClass().getName(), tm.getConstructorOrMethod().getName())
        : MethodHelper.calculateMethodCanonicalName(tm);
  }

  private boolean includeMethodFromIncludeExclude(ITestNGMethod tm, boolean isTestMethod) {
    boolean result = false;
    ConstructorOrMethod method = tm.getConstructorOrMethod();
    Map<String, String> includedGroups = m_includedGroups;
    Map<String, String> excludedGroups = m_excludedGroups;
    List<XmlInclude> includeList = includedMethodsFor(tm);

    // No groups and no methods are named. Include each method.
    if (includedGroups.isEmpty()
        && excludedGroups.isEmpty()
        && !hasIncludedMethods()
        && !hasExcludedMethods()) {
      result = true;
    } else if (includedGroups.isEmpty() && excludedGroups.isEmpty() && !isTestMethod) {
      // No groups are named, and this is a configuration method. Include it.
      result = true;
    } else if (!includeList.isEmpty() && !m_overrideIncludedMethods) {
      // An <include> tag names this method, and the group rules do not apply to such methods.
      result = true;
    } else {
      // Filter by the groups, then by the method names. A method must be in an included group and
      // in no excluded group. Here noGroupsSpecified is false, so that an empty list of included
      // groups includes each group.
      boolean noGroupsSpecified = false;
      String[] groups =
          Stream.of(
                  Optional.ofNullable(tm.getBeforeGroups()).orElse(new String[] {}),
                  Optional.ofNullable(tm.getGroups()).orElse(new String[] {}),
                  Optional.ofNullable(tm.getAfterGroups()).orElse(new String[] {}))
              .flatMap(Arrays::stream)
              .distinct()
              .toArray(String[]::new);
      boolean isIncludedInGroups = isIncluded(m_includedGroups.values(), noGroupsSpecified, groups);
      boolean isExcludedInGroups = isExcluded(m_excludedGroups.values(), groups);

      // Apply the groups first.
      if (isIncludedInGroups && !isExcludedInGroups) {
        result = true;
      } else if (isExcludedInGroups) {
        result = false;
      }

      if (isTestMethod) {
        // Then filter a test method by its name.
        Class<?> methodClass = method.getDeclaringClass();
        String fullMethodName = makeMethodName(methodClass.getName(), method.getName());

        // When no groups are named, an empty list of included methods includes no method.
        // Otherwise it includes each method.
        noGroupsSpecified = m_includedGroups.isEmpty() && m_excludedGroups.isEmpty();

        // Check the <include> and <exclude> tags of each class.
        for (XmlClass xmlClass : m_classes) {
          // Skip a class that is not the class of the method, a superclass or a subclass of it.
          Class<?> cls = xmlClass.getSupportClass();
          if (!assignable(methodClass, cls)) {
            continue;
          }

          List<String> includedMethods =
              createQualifiedMethodNames(xmlClass, toStringList(xmlClass.getIncludedMethods()));
          boolean isIncludedInMethods =
              isIncluded(includedMethods, noGroupsSpecified, fullMethodName);
          List<String> excludedMethods =
              createQualifiedMethodNames(xmlClass, xmlClass.getExcludedMethods());
          boolean isExcludedInMethods = isExcluded(excludedMethods, fullMethodName);
          if (result) {
            // The groups include the method. It must also pass the <include> and <exclude> tags.
            if (!xmlClass.getIncludedMethods().isEmpty()) {
              result = isIncludedInMethods;
            }
            if (!xmlClass.getExcludedMethods().isEmpty()) {
              result = result && !isExcludedInMethods;
            }
          }
          // A method that is not included yet stays out. The method names cannot add it back.
        }
      }
    }

    Package pkg = method.getDeclaringClass().getPackage();
    String methodName = pkg != null ? pkg.getName() + "." + method.getName() : method.getName();

    logInclusion(result ? "Including" : "Excluding", "method", methodName + "()");

    return result;
  }

  /**
   * Applies the <code>factory-instances</code> attribute of the &lt;include&gt; tags that name the
   * method. When the attribute names some of the instances that a <code>&#64;Factory</code>
   * created, only the methods of those instances run.
   *
   * <p>The filter does not apply when no tag has the attribute, or when no factory created the
   * instance of the method. Reading the index of the instance does not create the instance. So a
   * lazy factory is not affected.
   */
  private static boolean matchesFactoryInstances(ITestNGMethod tm, List<XmlInclude> includeList) {
    // Check the cheap case first. Most methods do not come from a factory, and then there is
    // nothing to filter.
    Optional<IFactoryInstance> instance = tm.getFactoryInstance();
    if (instance.isEmpty() || includeList.isEmpty()) {
      return true;
    }
    Set<Integer> wanted = new HashSet<>();
    for (XmlInclude include : includeList) {
      wanted.addAll(include.getFactoryInstances());
    }
    return wanted.isEmpty() || wanted.contains(instance.get().getIndex());
  }

  private static boolean assignable(Class<?> sourceClass, Class<?> targetClass) {
    return sourceClass.isAssignableFrom(targetClass) || targetClass.isAssignableFrom(sourceClass);
  }

  private void logInclusion(String including, String type, String name) {
    if (!m_logged.containsKey(name)) {
      log(including + " " + type + " " + name);
      m_logged.put(name, name);
    }
  }

  private boolean hasIncludedMethods() {
    for (XmlClass xmlClass : m_classes) {
      if (!xmlClass.getIncludedMethods().isEmpty()) {
        return true;
      }
    }

    return false;
  }

  private boolean hasExcludedMethods() {
    for (XmlClass xmlClass : m_classes) {
      if (!xmlClass.getExcludedMethods().isEmpty()) {
        return true;
      }
    }

    return false;
  }

  private static List<String> toStringList(List<XmlInclude> methods) {
    List<String> result = new ArrayList<>();
    for (XmlInclude m : methods) {
      result.add(m.getName());
    }
    return result;
  }

  private static List<String> createQualifiedMethodNames(XmlClass xmlClass, List<String> methods) {
    List<String> vResult = new ArrayList<>();
    Class<?> cls = xmlClass.getSupportClass();

    while (cls != null) {
      for (String im : methods) {
        Pattern pattern = Pattern.compile(asRegexp(im));
        Method[] allMethods = ReflectionHelper.getLocalMethods(cls);
        for (Method m : allMethods) {
          if (pattern.matcher(m.getName()).matches()) {
            vResult.add(makeMethodName(m.getDeclaringClass().getName(), m.getName()));
          }
        }
      }
      cls = cls.getSuperclass();
    }

    return vResult;
  }

  /**
   * Turns an {@code <include>} name or a group name from testng.xml into a regexp. A {@code $} in
   * the name is a plain character, not the end-of-input anchor of {@link Pattern}. A name that
   * holds an escaped {@code \$} anywhere is returned unchanged.
   *
   * @param xmlName - the name as the XML spells it.
   * @return the regexp.
   */
  public static String asRegexp(String xmlName) {
    if (xmlName.contains("\\$")) {
      return xmlName;
    }
    return xmlName.replaceAll("\\Q$\\E", QUOTED_DOLLAR);
  }

  /**
   * Tells if the name of an {@code <include>} tag selects a method with the name {@code
   * methodName}. The name is a regular expression, as {@link #asRegexp(String)} reads it, and it
   * must match the whole method name. A name that is not a valid regular expression selects no
   * method.
   *
   * @param name the name of the {@code <include>} tag.
   * @param methodName the name of the method.
   */
  public static boolean selects(String name, String methodName) {
    try {
      return Pattern.compile(asRegexp(name)).matcher(methodName).matches();
    } catch (PatternSyntaxException e) {
      return false;
    }
  }

  private static String makeMethodName(String className, String methodName) {
    return className + "." + methodName;
  }

  private static void checkMethod(Class<?> c, String methodName) {
    Pattern p = Pattern.compile(methodName);
    for (Method m : c.getMethods()) {
      if (p.matcher(m.getName()).matches()) {
        return;
      }
    }
    Utils.log(
        "Warning",
        2,
        "The regular expression \""
            + methodName
            + "\" didn't match any"
            + " method in class "
            + c.getName());
  }

  /**
   * Sets the {@code <class>} tags of the {@code <test>}. It records each {@code <include>} tag
   * under the class name and the include name. It logs a warning when an include name matches no
   * public method of the class.
   *
   * @param classes the {@code <class>} tags.
   */
  public void setXmlClasses(List<XmlClass> classes) {
    m_classes = classes;
    for (XmlClass c : classes) {
      for (XmlInclude m : c.getIncludedMethods()) {
        checkMethod(c.getSupportClass(), m.getName());
        String methodName = makeMethodName(c.getName(), m.getName());
        m_includedMethods.put(methodName, m);
      }
    }
  }

  /**
   * Returns the excluded groups. Each key equals its value, and both are a group name. A name can
   * be a regexp.
   *
   * @return the map itself, not a copy.
   */
  public Map<String, String> getExcludedGroups() {
    return m_excludedGroups;
  }

  /**
   * Returns the included groups. Each key equals its value, and both are a group name. A name can
   * be a regexp. The first call to {@link #includeMethod} adds the groups that the included methods
   * depend on.
   *
   * @return the map itself, not a copy.
   */
  public Map<String, String> getIncludedGroups() {
    return m_includedGroups;
  }

  /**
   * Sets the excluded groups. The selector keeps the map and does not copy it.
   *
   * @param excludedGroups maps each group name to itself.
   */
  public void setExcludedGroups(Map<String, String> excludedGroups) {
    m_excludedGroups = excludedGroups;
  }

  /**
   * Sets the included groups. The selector keeps the map, and adds to it on the first call to
   * {@link #includeMethod}.
   *
   * @param includedGroups maps each group name to itself.
   */
  public void setIncludedGroups(Map<String, String> includedGroups) {
    m_includedGroups = includedGroups;
  }

  private static boolean isIncluded(
      Collection<String> includedGroups, boolean noGroupsSpecified, String... groups) {
    if (noGroupsSpecified) {
      return isMemberOf(includedGroups, groups);
    }
    return includedGroups.isEmpty() || isMemberOf(includedGroups, groups);
  }

  private static boolean isExcluded(Collection<String> excludedGroups, String... groups) {
    return isMemberOf(excludedGroups, groups);
  }

  /**
   * Tells whether one of the names matches one of the regexps.
   *
   * @param list the regexps, as testng.xml spells them.
   * @param groups the names to check. They are group names or qualified method names.
   */
  private static boolean isMemberOf(Collection<String> list, String... groups) {
    for (String group : groups) {
      for (String o : list) {
        String regexpStr = asRegexp(o);
        if (Pattern.matches(regexpStr, group)) {
          return true;
        }
      }
    }

    return false;
  }

  private static void log(String s) {
    Utils.log("XmlMethodSelector", 4, s);
  }

  /**
   * Sets the script that selects the methods. A script replaces the groups and the {@code
   * <include>} and {@code <exclude>} tags.
   *
   * @param script the script, or {@code null} to use the groups and the tags.
   */
  public void setScript(@Nullable XmlScript script) {
    setScript(script, RuntimeBehavior.isScriptSelectionEnabled());
  }

  /**
   * Sets the script with the runner's script selection setting.
   *
   * @param script the script, or {@code null} to use the groups and the tags.
   * @param enabled whether the runner enabled script selection.
   */
  public void setScript(@Nullable XmlScript script, boolean enabled) {
    scriptSelector =
        script == null ? null : ScriptSelectorFactory.getScriptSelector(script, enabled);
  }

  @Override
  public void setTestMethods(List<ITestNGMethod> testMethods) {
    // All the test methods of this <test>, bound to their classes. Not only the selected ones.
    m_testMethods = testMethods;
  }

  /**
   * Tells whether the group rules also apply to a test method that an {@code <include>} tag names.
   *
   * @return {@code true} when they apply. Then an {@code <include>} tag alone does not include a
   *     method.
   */
  public boolean getOverrideIncludedMethods() {
    return m_overrideIncludedMethods;
  }

  /**
   * Sets whether the group rules also apply to a test method that an {@code <include>} tag names.
   *
   * @param overrideIncludedMethods {@code true} to apply them.
   */
  public void setOverrideIncludedMethods(boolean overrideIncludedMethods) {
    m_overrideIncludedMethods = overrideIncludedMethods;
  }

  private void init(@Nullable IMethodSelectorContext context) {
    String[] groups = m_includedGroups.keySet().toArray(new String[0]);
    Set<String> groupClosure = new HashSet<>();
    Set<ITestNGMethod> methodClosure = new HashSet<>();

    // includeMethod() marks the selector as initialized before it calls init(). So these calls do
    // not run init() again, and they use the groups as the <test> names them.
    List<ITestNGMethod> includedMethods = new ArrayList<>();
    for (ITestNGMethod m : m_testMethods) {
      if (includeMethod(context, m, true)) {
        includedMethods.add(m);
      }
    }
    MethodGroupsHelper.findGroupTransitiveClosure(
        includedMethods, m_testMethods, groups, groupClosure, methodClosure);

    // When the <test> names included groups, add the closure to them. The closure holds the
    // groups and the methods that the included methods depend on, direct or not. So a user who
    // includes group z, which depends on groups a, b and c, does not need to include a, b and c.
    // A dependsOnMethods value adds each method that it matches, as it does in a run with no
    // group filter.
    if (!m_includedGroups.isEmpty()) {
      // Add the groups of the closure to the included groups.
      for (String g : groupClosure) {
        log("Including group " + (m_includedGroups.containsKey(g) ? ": " : "(implicitly): ") + g);
        m_includedGroups.put(g, g);
      }

      // Add the methods of the closure to the included methods.
      for (ITestNGMethod m : methodClosure) {
        String methodName = includedMethodKey(m);
        XmlInclude xi = new XmlInclude(methodName);
        // TODO: Set the XmlClass on this XmlInclude. Without it, the method does not get the
        // parameters of its class.
        m_includedMethods.put(methodName, xi);
        logInclusion("Including", "method ", methodName);
      }
    }
  }
}
