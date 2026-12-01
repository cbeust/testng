package org.testng.internal;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.testng.ITestNGMethod;
import org.testng.collections.CollectionUtils;
import org.testng.log4testng.Logger;

/**
 * Keeps the {@code @BeforeGroups} and {@code @AfterGroups} methods of a {@code <test>}, and decides
 * when each one runs.
 *
 * <p>The invokers share one object across threads, so this class guards its state with locks.
 *
 * @since 5.3 (Mar 2, 2006)
 */
public class ConfigurationGroupMethods {

  /** The {@code @BeforeGroups} methods, by group name. */
  private final Map<String, List<ITestNGMethod>> m_beforeGroupsMethods;

  private final AutoCloseableLock beforeGroups = new AutoCloseableLock();
  private final Map<String, CountDownLatch> beforeGroupsThatHaveAlreadyRun =
      new ConcurrentHashMap<>();

  private final AutoCloseableLock afterGroups = new AutoCloseableLock();
  private final Set<String> afterGroupsThatHaveAlreadyRun =
      Collections.newSetFromMap(new ConcurrentHashMap<>());

  /** The {@code @AfterGroups} methods, by group name. */
  private final Map<String, List<ITestNGMethod>> m_afterGroupsMethods;

  /** The test methods that run. */
  private final ITestNGMethod[] m_allMethods;

  /** For each group, the test methods of the group that still have to finish. */
  private volatile @Nullable Map<String, List<ITestNGMethod>> m_afterGroupsMap = null;

  /**
   * Creates the object for one run of a {@code <test>}.
   *
   * @param container the test methods that run.
   * @param beforeGroupsMethods the {@code @BeforeGroups} methods, by group name.
   * @param afterGroupsMethods the {@code @AfterGroups} methods, by group name.
   */
  public ConfigurationGroupMethods(
      IContainer<ITestNGMethod> container,
      Map<String, List<ITestNGMethod>> beforeGroupsMethods,
      Map<String, List<ITestNGMethod>> afterGroupsMethods) {
    m_allMethods = container.getItems();
    m_beforeGroupsMethods = new ConcurrentHashMap<>(beforeGroupsMethods);
    m_afterGroupsMethods = new ConcurrentHashMap<>(afterGroupsMethods);
  }

  /**
   * Returns the {@code @BeforeGroups} methods that have not run yet, by group name.
   *
   * @return the live map, not a copy.
   */
  public Map<String, List<ITestNGMethod>> getBeforeGroupsMethods() {
    return m_beforeGroupsMethods;
  }

  /**
   * Returns the {@code @AfterGroups} methods that have not run yet, by group name.
   *
   * @return the live map, not a copy.
   */
  public Map<String, List<ITestNGMethod>> getAfterGroupsMethods() {
    return m_afterGroupsMethods;
  }

  /**
   * Returns the {@code @BeforeGroups} methods to run for {@code groups}.
   *
   * <p>Only the first caller for a group gets its methods. A later caller for the same group waits
   * until {@link #removeBeforeGroups} marks the group as done, and then gets nothing for it. So the
   * methods run once, before the first test method of the group.
   *
   * @param groups the groups of the test method that is about to run.
   * @return the methods to run now, maybe none.
   */
  public List<ITestNGMethod> getBeforeGroupMethodsForGroup(String[] groups) {
    if (groups.length == 0) {
      return Collections.emptyList();
    }

    try (AutoCloseableLock ignore = beforeGroups.lock()) {
      return Arrays.stream(groups)
          .map(t -> retrieve(beforeGroupsThatHaveAlreadyRun, m_beforeGroupsMethods, t))
          .flatMap(Collection::stream)
          .collect(Collectors.toList());
    }
  }

  /**
   * Returns the {@code @AfterGroups} methods to run after {@code testMethod}.
   *
   * <p>A group gets its methods only when {@code testMethod} is the last of the group to finish,
   * and only once. An {@code @AfterGroups} method of several groups also waits for the other
   * groups. It runs when each of its groups is a group of {@code testMethod}, or has no method
   * left.
   *
   * @param testMethod the test method that finished.
   * @return the methods to run now, maybe none. The list is empty while {@code testMethod} has more
   *     invocations to run.
   */
  public List<ITestNGMethod> getAfterGroupMethods(ITestNGMethod testMethod) {
    if (testMethod.hasMoreInvocation() || testMethod.getGroups().length == 0) {
      return Collections.emptyList();
    }

    Set<String> methodGroups = new HashSet<>(Arrays.asList(testMethod.getGroups()));
    try (AutoCloseableLock ignore = afterGroups.lock()) {
      return methodGroups.stream()
          .filter(t -> isLastMethodForGroup(t, testMethod))
          .map(t -> retrieve(afterGroupsThatHaveAlreadyRun, m_afterGroupsMethods, t))
          .flatMap(Collection::stream)
          .filter(t -> isAfterGroupAllowedToRunAfterTestMethod(t, methodGroups))
          .collect(Collectors.toList());
    }
  }

  private boolean isAfterGroupAllowedToRunAfterTestMethod(
      ITestNGMethod afterGroupMethod, Set<String> testMethodGroups) {
    String[] afterGroupMethodGroups = afterGroupMethod.getAfterGroups();
    if (afterGroupMethodGroups.length == 1
        || testMethodGroups.containsAll(Arrays.asList(afterGroupMethodGroups))) {
      return true;
    }
    return Arrays.stream(afterGroupMethodGroups)
        .allMatch(
            t ->
                testMethodGroups.contains(t)
                    || !CollectionUtils.hasElements(afterGroupsMap().get(t)));
  }

  /**
   * Marks the {@code @BeforeGroups} methods of {@code groups} as done. The callers that wait for
   * these groups in {@link #getBeforeGroupMethodsForGroup} then go on.
   *
   * @param groups the groups whose methods ran.
   */
  public void removeBeforeGroups(String[] groups) {
    for (String group : groups) {
      m_beforeGroupsMethods.remove(group);
      CountDownLatch latch = beforeGroupsThatHaveAlreadyRun.get(group);
      if (latch != null) {
        latch.countDown();
      }
    }
  }

  /**
   * Removes the {@code @AfterGroups} methods of {@code groups}, so that they do not run again.
   *
   * @param groups the groups whose methods ran.
   */
  public void removeAfterGroups(Collection<String> groups) {
    for (String group : groups) {
      m_afterGroupsMethods.remove(group);
    }
  }

  /**
   * Removes {@code method} from the methods of {@code group} that still have to finish. Then tells
   * if no method of the group is left, which is when the {@code @AfterGroups} methods can run.
   *
   * @param group the group name.
   * @param method the test method that finished.
   * @return {@code true} when {@code method} was the last method of the group.
   */
  private boolean isLastMethodForGroup(String group, ITestNGMethod method) {
    List<ITestNGMethod> methodsInGroup = afterGroupsMap().get(group);

    if (null == methodsInGroup || methodsInGroup.isEmpty()) {
      return true;
    }

    methodsInGroup.remove(method);

    // List.remove() compares with equals(), not ==. That matters, because method can be a copy of
    // the object in the list.
    return methodsInGroup.isEmpty();
  }

  /**
   * Returns, for each group, the test methods that still have to finish. Builds the map on first
   * use. The caller holds the {@code afterGroups} lock.
   */
  private Map<String, List<ITestNGMethod>> afterGroupsMap() {
    Map<String, List<ITestNGMethod>> cached = m_afterGroupsMap;
    if (cached == null) {
      cached = initializeAfterGroupsMap();
      m_afterGroupsMap = cached;
    }
    return cached;
  }

  private Map<String, List<ITestNGMethod>> initializeAfterGroupsMap() {
    Map<String, List<ITestNGMethod>> result = new ConcurrentHashMap<>();
    for (ITestNGMethod m : m_allMethods) {
      String[] groups = m.getGroups();
      for (String g : groups) {
        List<ITestNGMethod> methodsInGroup = result.computeIfAbsent(g, key -> new ArrayList<>());
        methodsInGroup.add(m);
      }
    }

    try (AutoCloseableLock ignore = afterGroups.lock()) {
      afterGroupsThatHaveAlreadyRun.clear();
    }

    return result;
  }

  private static List<ITestNGMethod> retrieve(
      Map<String, CountDownLatch> tracker, Map<String, List<ITestNGMethod>> map, String group) {
    if (tracker.containsKey(group)) {
      try {
        tracker.get(group).await();
      } catch (InterruptedException handled) {
        Logger.getLogger(ConfigurationGroupMethods.class).error(handled.getMessage(), handled);
        Thread.currentThread().interrupt();
      }
      return Collections.emptyList();
    }
    tracker.put(group, new CountDownLatch(1));
    return map.getOrDefault(group, Collections.emptyList());
  }

  private static List<ITestNGMethod> retrieve(
      Set<String> tracker, Map<String, List<ITestNGMethod>> map, String group) {
    if (tracker.contains(group)) {
      return Collections.emptyList();
    }
    tracker.add(group);
    return map.getOrDefault(group, Collections.emptyList());
  }
}
