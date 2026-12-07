package org.testng.internal;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.testng.ITestNGMethod;
import org.testng.TestNGException;
import org.testng.internal.collections.Pair;

/**
 * Makes the configuration methods of a class hierarchy run in the order of the hierarchy.
 *
 * <p>A before method of a base class runs before a before method of a subclass. An after method of
 * a subclass runs before an after method of a base class.
 */
public class MethodInheritance {

  /**
   * Orders two methods by the class hierarchy. It does not follow the rules of {@link Comparator}
   * (GITHUB-3674). A sort of many methods can throw an {@link IllegalArgumentException}.
   *
   * <ul>
   *   <li>It returns -1 when the class of {@code o1} is the class of {@code o2}, or a superclass of
   *       it. So for two methods of the same class, it returns -1 in both directions.
   *   <li>It returns 1 when the class of {@code o1} is a subclass of the class of {@code o2}.
   *   <li>It returns -2 when the classes are not related. That is also so in both directions.
   * </ul>
   */
  private static final Comparator<ITestNGMethod> COMPARATOR =
      (o1, o2) -> {
        int result = -2;
        Class<?> thisClass = o1.getRealClass();
        Class<?> otherClass = o2.getRealClass();
        if (thisClass.isAssignableFrom(otherClass)) {
          result = -1;
        } else if (otherClass.isAssignableFrom(thisClass)) {
          result = 1;
        } else if (o1.equals(o2)) {
          result = 0;
        }
        return result;
      };

  /**
   * Returns the list of the first class in {@code map} that is {@code methodClass} or a superclass
   * of it, or {@code null} when there is none.
   */
  private static @Nullable List<ITestNGMethod> findMethodListSuperClass(
      Map<Class<?>, List<ITestNGMethod>> map, Class<? extends ITestNGMethod> methodClass) {
    return map.entrySet().stream()
        .parallel()
        .filter(each -> each.getKey().isAssignableFrom(methodClass))
        .map(Entry::getValue)
        .findFirst()
        .orElse(null);
  }

  /**
   * Returns the first class in {@code map} that is {@code methodClass} or a subclass of it, or
   * {@code null} when there is none.
   */
  private static @Nullable Class<?> findSubClass(
      Map<Class<?>, List<ITestNGMethod>> map, Class<? extends ITestNGMethod> methodClass) {
    return map.keySet().stream()
        .parallel()
        .filter(methodClass::isAssignableFrom)
        .findFirst()
        .orElse(null);
  }

  /**
   * Adds dependencies between the configuration methods, so that they follow the class hierarchy.
   *
   * <p>It adds a dependency only when the two methods have no dependency between them yet, direct
   * or not. So the new dependencies do not close a cycle.
   *
   * @param methods the configuration methods of one kind.
   * @param before {@code true} for before methods, which run from the base class to the subclass.
   *     {@code false} for after methods, which run from the subclass to the base class.
   */
  public static void fixMethodInheritance(ITestNGMethod[] methods, boolean before) {
    // For each class hierarchy, the methods of its classes. The key is the highest class of the
    // hierarchy found so far.
    Map<Class<?>, List<ITestNGMethod>> map = new HashMap<>();

    // Put each method in the list of its class hierarchy.
    for (ITestNGMethod method : methods) {
      Class<? extends ITestNGMethod> methodClass = method.getRealClass();
      List<ITestNGMethod> l = findMethodListSuperClass(map, methodClass);
      if (null != l) {
        l.add(method);
      } else {
        Class<?> subClass = findSubClass(map, methodClass);
        List<ITestNGMethod> subClassMethods = subClass == null ? null : map.get(subClass);
        if (null != subClassMethods) {
          l = subClassMethods;
          l.add(method);
          map.remove(subClass);
          map.put(methodClass, l);
        } else {
          l = new ArrayList<>();
          l.add(method);
          map.put(methodClass, l);
        }
      }
    }

    // First collect the new dependencies of all the hierarchies. Then add them one at a time, and
    // check each one for a cycle against the dependencies added before it. If a hierarchy added
    // its dependencies while another one read them, the two could each see a safe dependency and
    // together close a cycle.
    List<Pair<ITestNGMethod, ITestNGMethod>> candidates = new ArrayList<>();
    map.values().stream()
        .filter(l -> l.size() > 1)
        .forEach(
            l -> {
              sortMethodsByInheritance(l, before);
              for (int i = 0; i < l.size() - 1; i++) {
                ITestNGMethod m1 = l.get(i);
                for (int j = i + 1; j < l.size(); j++) {
                  ITestNGMethod m2 = l.get(j);
                  boolean notEffectivelyEqual = !equalsEffectiveClass(m1, m2);
                  boolean upstreamHierarchy = hasUpstreamHierarchy(m1, m2);
                  boolean shouldConsider =
                      before ? notEffectivelyEqual && upstreamHierarchy : notEffectivelyEqual;
                  // Only an existing dependency, from dependsOnMethods or dependsOnGroups, stops
                  // this one. The groups of a method do not stop it.
                  if (shouldConsider && !dependencyExists(m1, m2, methods)) {
                    candidates.add(Pair.of(m2, m1));
                  }
                }
              }
            });

    candidates.sort(
        Comparator.comparing(
                (Pair<ITestNGMethod, ITestNGMethod> edge) ->
                    MethodHelper.calculateMethodCanonicalName(edge.first()))
            .thenComparing(edge -> MethodHelper.calculateMethodCanonicalName(edge.second())));
    for (Pair<ITestNGMethod, ITestNGMethod> edge : candidates) {
      ITestNGMethod m2 = edge.first();
      ITestNGMethod m1 = edge.second();
      if (!dependencyExists(m1, m2, methods)) {
        Utils.log("MethodInheritance", 4, m2 + " DEPENDS ON " + m1);
        m2.addMethodDependedUpon(MethodHelper.calculateMethodCanonicalName(m1));
      }
    }
  }

  private static boolean hasUpstreamHierarchy(ITestNGMethod m1, ITestNGMethod m2) {
    Class<?> c1 = m1.getRealClass();
    Class<?> c2 = m2.getRealClass();
    if (c1.equals(c2)) {
      return false;
    }
    return c1.isAssignableFrom(c2);
  }

  private static boolean dependencyExists(
      ITestNGMethod m1, ITestNGMethod m2, ITestNGMethod[] methods) {
    return canReach(m1, m2, methods) || canReach(m2, m1, methods);
  }

  /**
   * Tells if {@code target} is a predecessor of {@code from}, direct or not, through {@code
   * dependsOnMethods} or {@code dependsOnGroups}. A check of the direct predecessors only would
   * miss a chain that mixes the two. A new dependency could then close a cycle (GITHUB-2432).
   */
  private static boolean canReach(
      ITestNGMethod from, ITestNGMethod target, ITestNGMethod[] methods) {
    Deque<ITestNGMethod> stack = new ArrayDeque<>();
    Set<ITestNGMethod> seen = new HashSet<>();
    stack.push(from);
    seen.add(from);
    while (!stack.isEmpty()) {
      ITestNGMethod current = stack.pop();
      for (ITestNGMethod next : directDependencies(current, methods)) {
        if (next.equals(target)) {
          return true;
        }
        if (seen.add(next)) {
          stack.push(next);
        }
      }
    }
    return false;
  }

  private static List<ITestNGMethod> directDependencies(
      ITestNGMethod method, ITestNGMethod[] methods) {
    List<ITestNGMethod> dependencies = new ArrayList<>();
    if (method.getMethodsDependedUpon().length > 0) {
      try {
        Collections.addAll(dependencies, MethodHelper.findDependedUponMethods(method, methods));
      } catch (TestNGException ignored) {
        // MethodHelper.sortMethods reports a dependsOnMethods value that names no method. Do not
        // throw a different error here.
      }
    }
    for (String group : method.getGroupsDependedUpon()) {
      Collections.addAll(
          dependencies, MethodGroupsHelper.findMethodsThatBelongToGroup(method, methods, group));
    }
    return dependencies;
  }

  private static boolean equalsEffectiveClass(ITestNGMethod m1, ITestNGMethod m2) {
    try {
      Class<?> c1 = m1.getRealClass();
      Class<?> c2 = m2.getRealClass();
      return Objects.equals(c1, c2);
    } catch (Exception ex) {
      return false;
    }
  }

  /**
   * Sorts the methods of one class hierarchy. With {@code baseClassToChild}, the methods of the
   * base class come first. Without it, the methods of the subclasses come first.
   */
  private static void sortMethodsByInheritance(
      List<ITestNGMethod> methods, boolean baseClassToChild) {
    methods.sort(COMPARATOR);
    if (!baseClassToChild) {
      Collections.reverse(methods);
    }
  }
}
