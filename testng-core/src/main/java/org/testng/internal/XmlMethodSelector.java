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
 * This class is the default method selector used by TestNG to determine which methods need to be
 * included and excluded based on the specification given in testng.xml.
 */
// TODO: Need to investigate as to why is m_includedGroups/m_excludedGroups being created as a map
// even though
// We are only working with the values and the keys are completely ignored.
public class XmlMethodSelector implements IMethodSelector {

  private static final String QUOTED_DOLLAR = Matcher.quoteReplacement("\\$");

  // List of methods included implicitly
  private final ListMultiMap<String, XmlInclude> m_includedMethods = Maps.newListMultiMap();
  private final Map<String, String> m_logged = new HashMap<>();

  // Groups included and excluded for this run
  private Map<String, String> m_includedGroups = new HashMap<>();
  private Map<String, String> m_excludedGroups = new HashMap<>();
  private List<XmlClass> m_classes = Collections.emptyList();
  private @Nullable ScriptMethodSelector scriptSelector;
  private boolean m_isInitialized = false;
  private List<ITestNGMethod> m_testMethods = Collections.emptyList();

  // Group inclusions override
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
    // Applied whichever path selected the method: which factory instance a method is bound to is
    // orthogonal to how it was picked, and FailedReporter carries the source suite's script
    // selector into the regenerated one -- so gating this inside the include/exclude path alone
    // would silently drop the filter from exactly the suites the attribute exists for.
    return included && matchesFactoryInstances(tm, includedMethodsFor(tm));
  }

  /** @return - The &lt;include&gt; tags that name this method, empty when none do. */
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

    // No groups were specified:
    if (includedGroups.isEmpty()
        && excludedGroups.isEmpty()
        && !hasIncludedMethods()
        && !hasExcludedMethods()) {
      // If we don't include or exclude any methods, method is in
      result = true;
    } else if (includedGroups.isEmpty() && excludedGroups.isEmpty() && !isTestMethod) {
      // If it's a configuration method and no groups were requested, we want it in
      result = true;
    } else if (!includeList.isEmpty() && !m_overrideIncludedMethods) {
      // Is this method included implicitly and are we not overriding inclusions by group
      // exclusions?
      result = true;
    } else { // Include or Exclude groups were specified:
      // Only add this method if it belongs to an included group and not
      // to an excluded group
      boolean noGroupsSpecified = false; /* Explicitly disable logic to consider size for groups */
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

      // Calculate the run methods by groups first
      if (isIncludedInGroups && !isExcludedInGroups) {
        result = true;
      } else if (isExcludedInGroups) {
        result = false;
      }

      if (isTestMethod) {
        // Now filter by method name
        Class<?> methodClass = method.getDeclaringClass();
        String fullMethodName = makeMethodName(methodClass.getName(), method.getName());

        // Check if groups was involved or not. If groups was not involved then we should not be
        // involving the size of the list for evaluation of "isIncluded"
        noGroupsSpecified = m_includedGroups.isEmpty() && m_excludedGroups.isEmpty();

        // Iterate through all the classes so we can gather all the included and
        // excluded methods
        for (XmlClass xmlClass : m_classes) {
          // Only consider included/excluded methods that belong to the same class
          // we are looking at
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
            // If we're about to include this method by group, make sure
            // it's included by method and not excluded by method
            if (!xmlClass.getIncludedMethods().isEmpty()) {
              result = isIncludedInMethods;
            }
            if (!xmlClass.getExcludedMethods().isEmpty()) {
              result = result && !isExcludedInMethods;
            }
          }
          // otherwise it's already excluded and nothing will bring it back,
          // since exclusions preempt inclusions
        }
      }
    }

    Package pkg = method.getDeclaringClass().getPackage();
    String methodName = pkg != null ? pkg.getName() + "." + method.getName() : method.getName();

    logInclusion(result ? "Including" : "Excluding", "method", methodName + "()");

    return result;
  }

  /**
   * Applies the <code>factory-instances</code> attribute of the matching &lt;include&gt; tags: when
   * it names some of the instances a <code>&#64;Factory</code> produced, only the methods bound to
   * those instances run.
   *
   * <p>Not applicable, hence no filtering, when the attribute is absent or when the method was not
   * produced by a factory -- mirroring <code>invocation-numbers</code>, which is ignored for a
   * method that has no data provider. Reading the instance's index never instantiates it, so a lazy
   * factory is unaffected.
   */
  private static boolean matchesFactoryInstances(ITestNGMethod tm, List<XmlInclude> includeList) {
    // Ordered so the common case costs nothing: a method no factory produced cannot be filtered by
    // this axis, and that is almost every method of almost every suite.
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
   * Reads an {@code <include>} or group name from testng.xml as a regexp: a {@code $} in it is a
   * literal, not the end-of-input anchor it would be to {@link Pattern}.
   *
   * @param xmlName - the name as the XML spells it.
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

  /** @return Returns the excludedGroups. */
  public Map<String, String> getExcludedGroups() {
    return m_excludedGroups;
  }

  /** @return Returns the includedGroups. */
  public Map<String, String> getIncludedGroups() {
    return m_includedGroups;
  }

  /** @param excludedGroups The excludedGroups to set. */
  public void setExcludedGroups(Map<String, String> excludedGroups) {
    m_excludedGroups = excludedGroups;
  }

  /** @param includedGroups The includedGroups to set. */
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
   * @param groups Array of groups on the method
   * @param list Map of regexps of groups to be run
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

  public void setScript(@Nullable XmlScript script) {
    scriptSelector = script == null ? null : ScriptSelectorFactory.getScriptSelector(script);
  }

  @Override
  public void setTestMethods(List<ITestNGMethod> testMethods) {
    // Known methods for this <test>, already bound. Not the selected subset.
    m_testMethods = testMethods;
  }

  public boolean getOverrideIncludedMethods() {
    return m_overrideIncludedMethods;
  }

  public void setOverrideIncludedMethods(boolean overrideIncludedMethods) {
    m_overrideIncludedMethods = overrideIncludedMethods;
  }

  private void init(@Nullable IMethodSelectorContext context) {
    String[] groups = m_includedGroups.keySet().toArray(new String[0]);
    Set<String> groupClosure = new HashSet<>();
    Set<ITestNGMethod> methodClosure = new HashSet<>();

    List<ITestNGMethod> includedMethods = new ArrayList<>();
    for (ITestNGMethod m : m_testMethods) {
      if (includeMethod(context, m, true)) {
        includedMethods.add(m);
      }
    }
    MethodGroupsHelper.findGroupTransitiveClosure(
        includedMethods, m_testMethods, groups, groupClosure, methodClosure);

    // If we are asked to include or exclude specific groups, calculate
    // the transitive closure of all the included groups.  If no include groups
    // were specified, don't do anything.
    // Any group that is part of the transitive closure but not part of
    // m_includedGroups is being added implicitly by TestNG so that if someone
    // includes a group z that depends on a, b and c, they don't need to
    // include a, b and c explicitly.
    if (!m_includedGroups.isEmpty()) {
      // Make the transitive closure our new included groups
      for (String g : groupClosure) {
        log("Including group " + (m_includedGroups.containsKey(g) ? ": " : "(implicitly): ") + g);
        m_includedGroups.put(g, g);
      }

      // Make the transitive closure our new included methods
      for (ITestNGMethod m : methodClosure) {
        String methodName = includedMethodKey(m);
        XmlInclude xi = new XmlInclude(methodName);
        // TODO: set the XmlClass on this xi or we won't get inheritance of parameters
        m_includedMethods.put(methodName, xi);
        logInclusion("Including", "method ", methodName);
      }
    }
  }
}
