package org.testng.internal;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import org.testng.DependencyMap;
import org.testng.ITestNGMethod;
import org.testng.TestRunner;
import org.testng.collections.ListMultiMap;
import org.testng.collections.Maps;
import org.testng.xml.XmlClass;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlSuite.ParallelMode;
import org.testng.xml.XmlTest;

/** Builds the graph that orders the test methods of a {@code <test>}. See {@link DynamicGraph}. */
public final class DynamicGraphHelper {

  private DynamicGraphHelper() {
    // A class of static methods only. Nobody creates an instance.
  }

  /**
   * Builds the graph for a {@code <test>} that has no {@code @BeforeGroups} method.
   *
   * @param methods the test methods.
   * @param xmlTest the {@code <test>} of the methods.
   * @return the new graph.
   */
  public static DynamicGraph<ITestNGMethod> createDynamicGraph(
      ITestNGMethod[] methods, XmlTest xmlTest) {
    return createDynamicGraph(methods, xmlTest, Collections.emptyMap());
  }

  /**
   * Builds the graph that orders the test methods of a {@code <test>}.
   *
   * <p>The graph has an edge for each of these order rules:
   *
   * <ul>
   *   <li>The {@code dependsOnMethods} and {@code dependsOnGroups} of each test method.
   *   <li>The {@code dependsOnGroups} of a {@code @BeforeGroups} method. The test methods of its
   *       groups take that dependency over.
   *   <li>The order of the classes in the XML, when {@code preserve-order} is on, the {@code
   *       <test>} has no parallel mode, and no method depends on a group.
   *   <li>The order of the test instances, when {@code group-by-instances} is on, and the {@code
   *       <test>} does not run with {@code parallel="instances"}.
   * </ul>
   *
   * @param methods the test methods.
   * @param xmlTest the {@code <test>} of the methods.
   * @param beforeGroupsMethods the {@code @BeforeGroups} methods of the {@code <test>}, by the
   *     group that they run before, as {@link ConfigurationGroupMethods} holds them.
   * @return the new graph.
   */
  public static DynamicGraph<ITestNGMethod> createDynamicGraph(
      ITestNGMethod[] methods,
      XmlTest xmlTest,
      Map<String, List<ITestNGMethod>> beforeGroupsMethods) {
    DynamicGraph<ITestNGMethod> result = new DynamicGraph<>();

    DependencyMap dependencyMap = new DependencyMap(methods);
    Map<String, Map<String, List<ITestNGMethod>>> inheritedDependencies =
        inheritedGroupDependencies(methods, beforeGroupsMethods);

    // Track whether a method depends on a group. Then ignore preserve-order, because a group
    // dependency links classes, and those links together with preserve-order can make a cycle.
    final AtomicBoolean hasDependencies = new AtomicBoolean(false);
    Arrays.stream(methods)
        .forEach(
            m -> {
              // Add the method to the graph. This fails only when an equal method is in the graph
              // already. Then add the method again inside a WrappedTestNGMethod. The wrapper has
              // another hash code, so the graph keeps both.
              boolean added = result.addNode(m);
              if (!added) {
                result.addNode(new WrappedTestNGMethod(m));
              }

              String[] dependentMethods = m.getMethodsDependedUpon();
              Arrays.stream(dependentMethods)
                  .parallel()
                  .forEach(
                      d -> {
                        ITestNGMethod dm = dependencyMap.getMethodDependingOn(d, m);
                        // A method depending on itself needs no guard here: Edges.addEdge drops a
                        // self edge by equals.
                        result.addEdge(TestRunner.PriorityWeight.dependsOnMethods.ordinal(), m, dm);
                      });

              String[] dependentGroups = m.getGroupsDependedUpon();
              if (dependentGroups.length != 0) {
                hasDependencies.set(true);
              }
              Arrays.stream(dependentGroups)
                  .parallel()
                  .forEach(
                      d -> {
                        List<ITestNGMethod> dg = dependencyMap.getMethodsThatBelongTo(d, m);
                        dg.parallelStream()
                            .forEach(
                                ddm ->
                                    result.addEdge(
                                        TestRunner.PriorityWeight.dependsOnGroups.ordinal(),
                                        m,
                                        ddm));
                      });

              if (!inheritedDependencies.isEmpty()) {
                for (String ownGroup : m.getGroups()) {
                  Map<String, List<ITestNGMethod>> inherited =
                      inheritedDependencies.getOrDefault(ownGroup, Collections.emptyMap());
                  for (Map.Entry<String, List<ITestNGMethod>> each : inherited.entrySet()) {
                    // Skip a group that the method belongs to. When each member of a group
                    // depends on the others, that is a cycle, not a dependency. The check uses the
                    // same expression that found the group. So a pattern leaves out the method in
                    // the same way as a plain group name.
                    if (MethodGroupsHelper.belongsToGroup(m, each.getKey())) {
                      continue;
                    }
                    hasDependencies.set(true);
                    result.addEdges(
                        TestRunner.PriorityWeight.dependsOnGroups.ordinal(), m, each.getValue());
                  }
                }
              }
            });

    // Preserve order
    // Do not preserve the order in a parallel run. Otherwise the suite would create several
    // threads, but one after the other. The run would look parallel, with several thread ids, but
    // it would still run one method at a time.
    if (!hasDependencies.get()
        && xmlTest.getParallel() == XmlSuite.ParallelMode.NONE
        && xmlTest.getPreserveOrder()) {
      // With preserve-order and the class order A, B, make each method of B depend on all the
      // methods of A.
      ListMultiMap<ITestNGMethod, ITestNGMethod> classDependencies =
          createClassDependencies(methods, xmlTest);

      for (Map.Entry<ITestNGMethod, List<ITestNGMethod>> es : classDependencies.entrySet()) {
        for (ITestNGMethod dm : es.getValue()) {
          result.addEdge(TestRunner.PriorityWeight.preserveOrder.ordinal(), dm, es.getKey());
        }
      }
    }

    // Group by instances
    if (canGroupByInstances(xmlTest)) {
      ListMultiMap<ITestNGMethod, ITestNGMethod> instanceDependencies =
          createInstanceDependencies(methods);
      for (Map.Entry<ITestNGMethod, List<ITestNGMethod>> es : instanceDependencies.entrySet()) {
        result.addEdges(
            TestRunner.PriorityWeight.groupByInstance.ordinal(), es.getKey(), es.getValue());
      }
    }

    return result;
  }

  /**
   * Finds the group dependencies that the test methods take over from {@code @BeforeGroups} methods
   * (GITHUB-2804).
   *
   * <p>A {@code @BeforeGroups} method is not a node of this graph. TestNG runs it just before the
   * first test method of a group that it runs before. For the same reason, {@code
   * MethodHelper.topologicalSort} leaves its group dependencies alone. So the test methods of its
   * groups must carry its {@code dependsOnGroups}.
   *
   * <p>This method leaves out {@code @AfterGroups} on purpose. Such a method runs after the last
   * method of its group. The only safe edge for it would make all of one group wait for all of the
   * other. That is stronger than the annotation asks for, and it would change the order of suites
   * that pass today.
   *
   * <p>This method matches the group that a {@code @BeforeGroups} method runs before by name.
   * {@link ConfigurationGroupMethods#getBeforeGroupMethodsForGroup(String[])} picks the method in
   * the same way when the test runs.
   *
   * @return for each group that a {@code @BeforeGroups} method runs before, the groups that the
   *     method depends on, each with its test methods. A group without a test method in this {@code
   *     <test>} is left out, so it changes nothing, as before.
   */
  private static Map<String, Map<String, List<ITestNGMethod>>> inheritedGroupDependencies(
      ITestNGMethod[] methods, Map<String, List<ITestNGMethod>> beforeGroupsMethods) {
    if (beforeGroupsMethods.isEmpty()) {
      return Collections.emptyMap();
    }
    // Finding the methods of a group reads every method. So do it once for each group name, not
    // once for each method that takes over the dependency. DependencyMap holds the same data, but
    // it throws for a group without methods, and a @BeforeGroups method that names such a group
    // must change nothing.
    Map<String, List<ITestNGMethod>> resolved = new HashMap<>();
    Map<String, Map<String, List<ITestNGMethod>>> result = new HashMap<>();
    for (Map.Entry<String, List<ITestNGMethod>> each : beforeGroupsMethods.entrySet()) {
      Map<String, List<ITestNGMethod>> inherited = new LinkedHashMap<>();
      for (ITestNGMethod configMethod : each.getValue()) {
        for (String dependency : configMethod.getGroupsDependedUpon()) {
          List<ITestNGMethod> targets =
              resolved.computeIfAbsent(
                  dependency,
                  d -> Arrays.asList(MethodGroupsHelper.findMethodsThatBelongToGroup(methods, d)));
          if (!targets.isEmpty()) {
            inherited.put(dependency, targets);
          }
        }
      }
      if (!inherited.isEmpty()) {
        result.put(each.getKey(), inherited);
      }
    }
    return Collections.unmodifiableMap(result);
  }

  private static Comparator<XmlClass> classComparator() {
    return Comparator.comparingInt(XmlClass::getIndex);
  }

  private static boolean canGroupByInstances(XmlTest xmlTest) {
    return xmlTest.getGroupByInstances() && !xmlTest.getParallel().equals(ParallelMode.INSTANCES);
  }

  private static ListMultiMap<ITestNGMethod, ITestNGMethod> createClassDependencies(
      ITestNGMethod[] methods, XmlTest test) {
    Map<String, List<ITestNGMethod>> classes = new HashMap<>();
    // Use a List to keep the order, and make sure not to add the same class twice.
    List<XmlClass> sortedClasses = new ArrayList<>();

    ListMultiMap<String, ITestNGMethod> methodsFromClass = Maps.newListMultiMap();
    for (ITestNGMethod m : methods) {
      methodsFromClass.put(Utils.requireTestClassOf(m).getName(), m);
    }

    final List<XmlClass> classesWithMethods =
        test.getXmlClasses().stream()
            .filter(xmlClass -> methodsFromClass.keySet().contains(xmlClass.getName()))
            .collect(Collectors.toList());

    for (XmlClass c : classesWithMethods) {
      classes.put(c.getName(), new ArrayList<>());
      if (!sortedClasses.contains(c)) {
        sortedClasses.add(c);
      }
    }

    // Sort the classes by their order in the XML.
    sortedClasses.sort(classComparator());

    Map<String, Integer> indexedClasses1 = new HashMap<>();
    Map<Integer, String> indexedClasses2 = new HashMap<>();
    int i = 0;
    for (XmlClass c : sortedClasses) {
      indexedClasses1.put(c.getName(), i);
      indexedClasses2.put(i, c.getName());
      i++;
    }

    ListMultiMap<ITestNGMethod, ITestNGMethod> result = Maps.newListMultiMap();
    for (ITestNGMethod m : methods) {
      String name = Utils.requireTestClassOf(m).getName();
      Integer index = indexedClasses1.get(name);
      // The index is null when the XML lists other classes than the classes of the methods. For
      // example, the XML lists only a factory that creates instances of another class. Then there
      // is no order to keep.
      if (index != null && index > 0) {
        // Make this method depend on all the methods of the class before it.
        String classDependedUpon = indexedClasses2.get(index - 1);
        List<ITestNGMethod> methodsDependedUpon = methodsFromClass.get(classDependedUpon);
        for (ITestNGMethod mdu : methodsDependedUpon) {
          result.put(mdu, m);
        }
      }
    }

    return result;
  }

  private static ListMultiMap<ITestNGMethod, ITestNGMethod> createInstanceDependencies(
      ITestNGMethod[] methods) {
    ListMultiMap<Object, ITestNGMethod> instanceMap = Maps.newSortedListMultiMap();
    for (ITestNGMethod m : methods) {
      // Key by the instance id, not by the instance. So building these dependencies never creates
      // a lazy @Factory instance.
      instanceMap.put(IInstanceIdentity.getInstanceId(m), m);
    }

    ListMultiMap<ITestNGMethod, ITestNGMethod> result = Maps.newListMultiMap();
    Object previousInstance = null;
    for (Map.Entry<Object, List<ITestNGMethod>> es : instanceMap.entrySet()) {
      if (previousInstance == null) {
        previousInstance = es.getKey();
      } else {
        List<ITestNGMethod> previousMethods = instanceMap.get(previousInstance);
        Object currentInstance = es.getKey();
        List<ITestNGMethod> currentMethods = instanceMap.get(currentInstance);
        // Make all the methods of this instance depend on the methods of the instance before it.
        for (ITestNGMethod cm : currentMethods) {
          for (ITestNGMethod pm : previousMethods) {
            result.put(cm, pm);
          }
        }
        previousInstance = currentInstance;
      }
    }

    return result;
  }
}
