package org.testng.internal;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.testng.ITestClass;
import org.testng.ITestNGMethod;
import org.testng.annotations.IConfigurationAnnotation;
import org.testng.annotations.ITestOrConfiguration;
import org.testng.internal.annotations.AnnotationHelper;
import org.testng.internal.annotations.IAnnotationFinder;
import org.testng.internal.collections.Pair;

/** Helps to select the test methods and the configuration methods by group. */
public class MethodGroupsHelper {

  private static final Map<String, Pattern> PATTERN_CACHE = new ConcurrentHashMap<>();
  private static final Map<Pair<String, String>, Boolean> MATCH_CACHE = new ConcurrentHashMap<>();

  /**
   * Puts each method in {@code outIncludedMethods} or in {@code outExcludedMethods}, by the
   * selectors of {@code runInfo}, which apply the included and the excluded groups.
   *
   * <p>A configuration method with {@code alwaysRun = true} is included without these checks.
   * Otherwise, a method is excluded when a {@code @Test} annotation disables it. For a
   * configuration method, the {@code enabled} value of its own annotation does not count here. With
   * {@code unique}, a method is excluded when a method with the same name in the same class
   * hierarchy is included already.
   */
  static void collectMethodsByGroup(
      ITestNGMethod[] methods,
      boolean forTests,
      List<ITestNGMethod> outIncludedMethods,
      List<ITestNGMethod> outExcludedMethods,
      RunInfo runInfo,
      IAnnotationFinder finder,
      boolean unique) {
    for (ITestNGMethod tm : methods) {
      boolean in = false;
      Method m = tm.getConstructorOrMethod().requireMethod();
      if (forTests) {
        in =
            MethodGroupsHelper.includeMethod(
                AnnotationHelper.findTest(finder, m),
                runInfo,
                tm,
                forTests,
                unique,
                outIncludedMethods);
      } else {
        IConfigurationAnnotation annotation =
            Objects.requireNonNull(
                AnnotationHelper.findConfiguration(finder, m),
                "a configuration method always carries a @Before/@After annotation");
        if (annotation.getAlwaysRun()) {
          if (!unique || MethodGroupsHelper.isMethodAlreadyNotPresent(outIncludedMethods, tm)) {
            in = true;
          }
        } else {
          in =
              MethodGroupsHelper.includeMethod(
                  AnnotationHelper.findTest(finder, tm),
                  runInfo,
                  tm,
                  forTests,
                  unique,
                  outIncludedMethods);
        }
      }
      if (in) {
        outIncludedMethods.add(tm);
      } else {
        outExcludedMethods.add(tm);
      }
    }
  }

  private static boolean includeMethod(
      @Nullable ITestOrConfiguration annotation,
      RunInfo runInfo,
      ITestNGMethod tm,
      boolean forTests,
      boolean unique,
      List<ITestNGMethod> outIncludedMethods) {
    boolean result = false;

    if (MethodHelper.isEnabled(annotation)) {
      if (runInfo.includeMethod(tm, forTests)) {
        if (unique) {
          if (MethodGroupsHelper.isMethodAlreadyNotPresent(outIncludedMethods, tm)) {
            result = true;
          }
        } else {
          result = true;
        }
      }
    }

    return result;
  }

  private static boolean isMethodAlreadyNotPresent(List<ITestNGMethod> result, ITestNGMethod tm) {
    Class<?> cls = tm.getConstructorOrMethod().getDeclaringClass();
    return result
        .parallelStream()
        .map(ITestNGMethod::getConstructorOrMethod)
        .filter(m -> m.getName().equals(tm.getConstructorOrMethod().getName()))
        .map(ConstructorOrMethod::getDeclaringClass)
        .noneMatch(eachCls -> eachCls.isAssignableFrom(cls) || cls.isAssignableFrom(eachCls));
  }

  /**
   * Returns the {@code @BeforeGroups} or the {@code @AfterGroups} methods of {@code classes}, by
   * group. A method is under each group that it runs before or after, and under each group that it
   * belongs to.
   *
   * @param classes the test classes.
   * @param before {@code true} for the {@code @BeforeGroups} methods, {@code false} for the
   *     {@code @AfterGroups} methods.
   * @return the methods, by group name.
   */
  public static Map<String, List<ITestNGMethod>> findGroupsMethods(
      Collection<ITestClass> classes, boolean before) {
    Map<String, List<ITestNGMethod>> result = new HashMap<>();
    for (ITestClass cls : classes) {
      ITestNGMethod[] methods = before ? cls.getBeforeGroupsMethods() : cls.getAfterGroupsMethods();
      for (ITestNGMethod method : methods) {
        String[] grp = before ? method.getBeforeGroups() : method.getAfterGroups();
        List<String> groups =
            Stream.concat(Arrays.stream(grp), Arrays.stream(method.getGroups()))
                .collect(Collectors.toList());
        for (String group : groups) {
          List<ITestNGMethod> methodList = result.computeIfAbsent(group, k -> new ArrayList<>());
          // NOTE(cbeust, 2007/01/23)
          // TestNG runs each @BeforeGroups or @AfterGroups method once, so add it once. A set would
          // make contains() faster, but this list is usually short.
          if (!methodList.contains(method)) {
            methodList.add(method);
          }
        }
      }
    }

    return result;
  }

  /**
   * Finds the methods and the groups that {@code includedMethods} depend on, direct or not, through
   * {@code dependsOnGroups} and {@code dependsOnMethods}.
   *
   * <p>The two kinds of value are not searched the same way:
   *
   * <ul>
   *   <li>A {@code dependsOnGroups} value is a regular expression. It adds the methods of each
   *       group that it matches.
   *   <li>A {@code dependsOnMethods} value adds at most one method. That is the first method in
   *       {@code allMethods} with exactly that qualified name. A regular expression adds no method
   *       here (GITHUB-3679).
   * </ul>
   *
   * @param includedMethods the methods to start from.
   * @param allMethods the methods to search.
   * @param includedGroups the groups to start from.
   * @param outGroups receives the groups to start from, and each group that a method depends on.
   * @param outMethods receives the methods to start from, and each method that they depend on.
   */
  protected static void findGroupTransitiveClosure(
      List<ITestNGMethod> includedMethods,
      List<ITestNGMethod> allMethods,
      String[] includedGroups,
      Set<String> outGroups,
      Set<ITestNGMethod> outMethods) {
    Map<ITestNGMethod, ITestNGMethod> runningMethods =
        includedMethods.stream().collect(Collectors.toMap(m -> m, m -> m));

    Map<String, String> runningGroups =
        Arrays.stream(includedGroups).collect(Collectors.toMap(g -> g, g -> g));

    boolean keepGoing = true;

    Map<ITestNGMethod, ITestNGMethod> newMethods = new HashMap<>();
    while (keepGoing) {
      for (ITestNGMethod m : includedMethods) {

        // Add the methods of each group that this method depends on.
        String[] ig = m.getGroupsDependedUpon();
        for (String g : ig) {
          if (!runningGroups.containsKey(g)) {
            // A new group. Add its methods.
            runningGroups.put(g, g);
            ITestNGMethod[] im =
                MethodGroupsHelper.findMethodsThatBelongToGroup(
                    m, allMethods.toArray(new ITestNGMethod[0]), g);
            for (ITestNGMethod thisMethod : im) {
              if (!runningMethods.containsKey(thisMethod)) {
                runningMethods.put(thisMethod, thisMethod);
                newMethods.put(thisMethod, thisMethod);
              }
            }
          }
        } // groups

        // Add each method that this method depends on.
        String[] mdu = m.getMethodsDependedUpon();
        for (String tm : mdu) {
          for (ITestNGMethod thisMethod : MethodGroupsHelper.findMethodsNamed(tm, m, allMethods)) {
            if (!runningMethods.containsKey(thisMethod)) {
              runningMethods.put(thisMethod, thisMethod);
              newMethods.put(thisMethod, thisMethod);
            }
          }
        }
      } // methods

      // Stop when this pass added no method.
      keepGoing = !newMethods.isEmpty();
      includedMethods = new ArrayList<>();
      includedMethods.addAll(newMethods.keySet());
      newMethods = new HashMap<>();
    } // while keepGoing

    outMethods.addAll(runningMethods.keySet());
    outGroups.addAll(runningGroups.keySet());
  }

  /**
   * Returns the methods that a {@code dependsOnMethods} value names, so that they join the group
   * closure the way the value brings its methods into a run with no filter. An exact match on the
   * qualified name wins. Otherwise the value is a regular expression, resolved the way {@link
   * MethodHelper#findDependedUponMethods} resolves it at run time: with a package prefix it matches
   * the qualified name, without it the simple method name, and a value that names no method gets a
   * second chance with the class of the method that carries the dependency in place of the class it
   * names.
   *
   * @param tm the {@code dependsOnMethods} value, as {@code method} spells it
   * @param method the method that carries the dependency
   * @param allMethods the methods of the {@code <test>} to search
   */
  private static List<ITestNGMethod> findMethodsNamed(
      String tm, ITestNGMethod method, List<ITestNGMethod> allMethods) {
    List<ITestNGMethod> exact =
        allMethods.stream()
            .filter(m -> m.getQualifiedName().equals(tm))
            .collect(Collectors.toList());
    if (!exact.isEmpty()) {
      return exact;
    }
    // Escapes $ in regexps as it is not meant for end - line matching, but inner class matches.
    Pattern pattern = getPattern(tm.replace("$", "\\$"));
    List<ITestNGMethod> matches =
        matchMethodsNamed(pattern, tm.indexOf('.') != -1, tm, method, allMethods);
    if (!matches.isEmpty()) {
      return matches;
    }
    int lastIndex = tm.lastIndexOf('.');
    if (lastIndex == -1) {
      return matches;
    }
    Class<?> clazz =
        method.getTestClass() != null
            ? method.getTestClass().getRealClass()
            : method.getRealClass();
    return matchMethodsNamed(
        getPattern(clazz.getName() + tm.substring(lastIndex)), true, tm, method, allMethods);
  }

  /**
   * The methods of {@code allMethods} whose name the pattern matches: with a package prefix in the
   * value, the qualified name of each method; without it, the simple method name. This is what
   * {@code MethodHelper.matchMethod} compares at run time. Only the methods the value may name take
   * part, the same eligibility {@code MethodHelper.findDependedUponMethods} applies to its
   * candidates: a method of another nested test class stays out unless the value spells the binary
   * name of its class (GITHUB-141).
   */
  private static List<ITestNGMethod> matchMethodsNamed(
      Pattern pattern,
      boolean usePackage,
      String dependency,
      ITestNGMethod dependant,
      List<ITestNGMethod> allMethods) {
    return allMethods.stream()
        .filter(m -> MethodHelper.canBeNamedBy(dependency, m, dependant))
        .filter(
            m -> {
              String name =
                  usePackage ? m.getQualifiedName() : m.getConstructorOrMethod().getName();
              return isMatch(pattern, name);
            })
        .collect(Collectors.toList());
  }

  /**
   * Returns the methods that belong to a group that {@code groupRegexp} matches. When there is
   * none, {@code method} records {@code groupRegexp} as its missing group, so that TestNG can
   * report the error on it.
   *
   * @param method the method that has the {@code dependsOnGroups} value.
   * @param methods the methods to search.
   * @param groupRegexp the regular expression for the group. It must match the whole group name.
   * @return the methods, or an empty array.
   */
  public static ITestNGMethod[] findMethodsThatBelongToGroup(
      ITestNGMethod method, ITestNGMethod[] methods, String groupRegexp) {
    ITestNGMethod[] found = findMethodsThatBelongToGroup(methods, groupRegexp);

    if (found.length == 0) {
      method.setMissingGroup(groupRegexp);
    }

    return found;
  }

  /**
   * Returns the methods that belong to a group that {@code groupRegexp} matches.
   *
   * @param methods the methods to search.
   * @param groupRegexp the regular expression for the group. It must match the whole group name.
   * @return the methods, or an empty array.
   */
  protected static ITestNGMethod[] findMethodsThatBelongToGroup(
      ITestNGMethod[] methods, String groupRegexp) {
    final Pattern pattern = getPattern(groupRegexp);
    return Arrays.stream(methods)
        .filter(tm -> belongsToGroup(tm, pattern))
        .toArray(ITestNGMethod[]::new);
  }

  /**
   * Tells if {@code method} belongs to a group that {@code groupRegexp} matches. {@link
   * #findMethodsThatBelongToGroup(ITestNGMethod[], String)} uses the same check on each method.
   *
   * @param method the method.
   * @param groupRegexp the regular expression for the group, as {@code dependsOnGroups} gives it.
   * @return {@code true} when the method belongs to such a group.
   */
  protected static boolean belongsToGroup(ITestNGMethod method, String groupRegexp) {
    return belongsToGroup(method, getPattern(groupRegexp));
  }

  private static boolean belongsToGroup(ITestNGMethod method, Pattern pattern) {
    return Arrays.stream(method.getGroups()).anyMatch(group -> isMatch(pattern, group));
  }

  private static Boolean isMatch(Pattern pattern, String group) {
    Pair<String, String> cacheKey = Pair.create(pattern.pattern(), group);
    return MATCH_CACHE.computeIfAbsent(cacheKey, k -> pattern.matcher(group).matches());
  }

  private static Pattern getPattern(String groupRegexp) {
    return PATTERN_CACHE.computeIfAbsent(groupRegexp, Pattern::compile);
  }
}
