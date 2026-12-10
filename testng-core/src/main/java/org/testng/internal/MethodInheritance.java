package org.testng.internal;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
   * Returns the length of the longest chain of supertypes above {@code type}. A superclass and an
   * interface both count as supertypes.
   *
   * <p>{@code depths} keeps the depth of each type that this method has measured. Without it, a
   * type that several chains share is measured once for each chain, and the number of chains can
   * grow exponentially with the number of interfaces.
   */
  private static int depth(Class<?> type, Map<Class<?>, Integer> depths) {
    Integer known = depths.get(type);
    if (known != null) {
      return known;
    }
    int depth = 0;
    Class<?> superclass = type.getSuperclass();
    if (superclass != null) {
      depth = depth(superclass, depths) + 1;
    }
    for (Class<?> each : type.getInterfaces()) {
      depth = Math.max(depth, depth(each, depths) + 1);
    }
    depths.put(type, depth);
    return depth;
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
    // After this sort, of two methods whose classes are a supertype and a subtype, the one that
    // must run first comes first. Methods of unrelated classes get no dependency between them.
    // Grouping the methods by class hierarchy first would miss a pair when a class joins two
    // hierarchies, such as a class that extends one class and implements an interface
    // (GITHUB-3693).
    List<ITestNGMethod> sorted = new ArrayList<>(Arrays.asList(methods));
    sortMethodsByInheritance(sorted, before);

    // First collect the new dependencies. Then add them one at a time, and check each one for a
    // cycle against the dependencies added before it.
    List<Pair<ITestNGMethod, ITestNGMethod>> candidates = new ArrayList<>();
    for (int i = 0; i < sorted.size() - 1; i++) {
      ITestNGMethod m1 = sorted.get(i);
      for (int j = i + 1; j < sorted.size(); j++) {
        ITestNGMethod m2 = sorted.get(j);
        boolean supertypeAndSubtype =
            before ? hasUpstreamHierarchy(m1, m2) : hasUpstreamHierarchy(m2, m1);
        // Only an existing dependency, from dependsOnMethods or dependsOnGroups, stops this one.
        // The groups of a method do not stop it.
        if (supertypeAndSubtype && !dependencyExists(m1, m2, methods)) {
          candidates.add(Pair.of(m2, m1));
        }
      }
    }

    candidates.sort(
        Comparator.comparing(
                (Pair<ITestNGMethod, ITestNGMethod> edge) ->
                    MethodHelper.calculateMethodCanonicalName(edge.first()))
            .thenComparing(edge -> MethodHelper.calculateMethodCanonicalName(edge.second())));
    for (Pair<ITestNGMethod, ITestNGMethod> edge : candidates) {
      ITestNGMethod m2 = edge.first();
      ITestNGMethod m1 = edge.second();
      String name = MethodHelper.calculateMethodCanonicalName(m1);
      if (!dependencyExists(m1, m2, methods) && !aMethodNamedReaches(name, m2, methods)) {
        Utils.log("MethodInheritance", 4, m2 + " DEPENDS ON " + m1);
        m2.addMethodDependedUpon(name);
      }
    }
  }

  /**
   * Whether a method named {@code name} already depends on {@code target}. A dependency names a
   * method without its parameter types, so a dependency on {@code name} is a dependency on each of
   * its overloads. When one of them depends on {@code target}, an inheritance dependency of {@code
   * target} on {@code name} closes a cycle, so it is left out and the explicit dependency is kept.
   */
  private static boolean aMethodNamedReaches(
      String name, ITestNGMethod target, ITestNGMethod[] methods) {
    for (ITestNGMethod each : methods) {
      if (name.equals(MethodHelper.calculateMethodCanonicalName(each))
          && canReach(each, target, methods)) {
        return true;
      }
    }
    return false;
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

  /**
   * Sorts the methods by the depth of their class in the type hierarchy. With {@code
   * baseClassToChild}, the methods of a base class come before the methods of its subclasses.
   * Without it, the methods of the subclasses come first.
   */
  private static void sortMethodsByInheritance(
      List<ITestNGMethod> methods, boolean baseClassToChild) {
    // Orders the methods by the depth of their class in the type hierarchy. A supertype has a
    // smaller depth than each of its subtypes. Methods of the same class compare as equal, and so
    // do methods of unrelated classes at the same depth, such as two subclasses of one class. So
    // this comparator follows the rules of Comparator, and the sort keeps the order of these
    // methods in both directions.
    Map<Class<?>, Integer> depths = new HashMap<>();
    Comparator<ITestNGMethod> byDepth =
        Comparator.comparingInt(method -> depth(method.getRealClass(), depths));
    methods.sort(baseClassToChild ? byDepth : byDepth.reversed());
  }
}
