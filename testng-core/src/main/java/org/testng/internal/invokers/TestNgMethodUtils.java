package org.testng.internal.invokers;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;
import org.testng.IClass;
import org.testng.ITestClass;
import org.testng.ITestNGMethod;
import org.testng.internal.BaseTestMethod;
import org.testng.internal.ConfigurationMethod;
import org.testng.internal.IInstanceIdentity;
import org.testng.internal.ITestClassConfigInfo;
import org.testng.internal.Utils;
import org.testng.internal.WrappedTestNGMethod;

/** Collections of helper methods to help deal with TestNG configuration methods */
class TestNgMethodUtils {

  private TestNgMethodUtils() {
    // Utility class. So hiding the constructor.
  }

  /**
   * A helper method that checks to see if a method is a configuration method or not.
   *
   * @param method - A {@link ITestNGMethod} object which needs to be checked.
   * @return - <code>true</code> if the method is a configuration method and false if its a test
   *     method.
   */
  static boolean isConfigurationMethod(ITestNGMethod method) {
    return isConfigurationMethod(method, false);
  }

  /**
   * A helper method that checks to see if a method is a configuration method or not.
   *
   * @param method - A {@link ITestNGMethod} object which needs to be checked.
   * @param includeGroupConfigs - <code>true</code> if before/after group configuration annotations
   *     are also to be taken into consideration.
   * @return - <code>true</code> if the method is a configuration method and false if its a test
   *     method.
   */
  private static boolean isConfigurationMethod(ITestNGMethod method, boolean includeGroupConfigs) {
    boolean flag =
        method.isBeforeMethodConfiguration()
            || method.isAfterMethodConfiguration()
            || method.isBeforeTestConfiguration()
            || method.isAfterTestConfiguration()
            || method.isBeforeClassConfiguration()
            || method.isAfterClassConfiguration()
            || method.isBeforeSuiteConfiguration()
            || method.isAfterSuiteConfiguration();
    if (includeGroupConfigs) {
      flag = flag || method.isBeforeGroupsConfiguration() || method.isAfterGroupsConfiguration();
    }
    return flag;
  }

  /**
   * A helper method which checks if a given method is a configuration method and is part of list of
   * TestNG methods
   *
   * @param method - A {@link ITestNGMethod} object which needs to be checked.
   * @param methods - A List of {@link ITestNGMethod} in which the check needs to be done.
   * @return - <code>true</code> if the method is a configuration method and exists in the list of
   *     methods passed.
   */
  private static boolean containsConfigurationMethod(
      ITestNGMethod method, List<ITestNGMethod> methods) {
    return isConfigurationMethod(method, true) && methods.contains(method);
  }

  static ITestNGMethod[] filterBeforeTestMethods(
      @Nullable Object instance,
      ITestClass testClass,
      BiPredicate<ITestNGMethod, IClass> predicate) {
    return filterBeforeTestMethods(instance, testClass, predicate, null);
  }

  static ITestNGMethod[] filterBeforeTestMethods(
      @Nullable Object instance,
      ITestClass testClass,
      BiPredicate<ITestNGMethod, IClass> predicate,
      @Nullable UUID instanceId) {
    return filterMethods(instance, testClass, methodsFor(testClass, instanceId, true), predicate);
  }

  static ITestNGMethod[] filterAfterTestMethods(
      @Nullable Object instance,
      ITestClass testClass,
      BiPredicate<ITestNGMethod, IClass> predicate) {
    return filterAfterTestMethods(instance, testClass, predicate, null);
  }

  static ITestNGMethod[] filterAfterTestMethods(
      @Nullable Object instance,
      ITestClass testClass,
      BiPredicate<ITestNGMethod, IClass> predicate,
      @Nullable UUID instanceId) {
    return filterMethods(instance, testClass, methodsFor(testClass, instanceId, false), predicate);
  }

  /**
   * The flat accessors copy every {@code @Factory} instance. The index answers one instance, but
   * only when the test class overrides it. The empty default on {@link ITestClassConfigInfo} is not
   * an index: treating it as one would drop method configurations for an older implementation.
   */
  private static ITestNGMethod[] methodsFor(
      ITestClass testClass, @Nullable UUID instanceId, boolean before) {
    if (instanceId != null && usesMethodIndex(testClass, before)) {
      ITestClassConfigInfo info = (ITestClassConfigInfo) testClass;
      List<ITestNGMethod> indexed =
          before
              ? info.getInstanceBeforeTestMethods(instanceId)
              : info.getInstanceAfterTestMethods(instanceId);
      return indexed.toArray(ITestNGMethod[]::new);
    }
    return before ? testClass.getBeforeTestMethods() : testClass.getAfterTestMethods();
  }

  /**
   * Per-class memo of whether the method index is overridden. A {@link ClassValue} drops the answer
   * with the class, so a one-off test class does not stay pinned.
   */
  private static final ClassValue<boolean[]> METHOD_INDEX =
      new ClassValue<>() {
        @Override
        protected boolean[] computeValue(Class<?> type) {
          return new boolean[] {
            overridesIndex(type, "getInstanceBeforeTestMethods"),
            overridesIndex(type, "getInstanceAfterTestMethods")
          };
        }
      };

  private static boolean usesMethodIndex(ITestClass testClass, boolean before) {
    if (!(testClass instanceof ITestClassConfigInfo)) {
      return false;
    }
    boolean[] support = METHOD_INDEX.get(testClass.getClass());
    return before ? support[0] : support[1];
  }

  private static boolean overridesIndex(Class<?> type, String name) {
    try {
      Method method = type.getMethod(name, UUID.class);
      return method.getDeclaringClass() != ITestClassConfigInfo.class;
    } catch (NoSuchMethodException ex) {
      return false;
    }
  }

  static @Nullable UUID instanceIdOf(ITestNGMethod method) {
    if (method instanceof IInstanceIdentity) {
      return ((IInstanceIdentity) method).getInstanceId();
    }
    return null;
  }

  /**
   * The id the invoker should use to read the method index. A {@link WrappedTestNGMethod} around a
   * non-{@link org.testng.internal.BaseTestMethod} invents a UUID so the graph can hold a
   * duplicate. That UUID is not an index key, so the flat scan is the compatible path.
   */
  static @Nullable UUID configInstanceId(ITestNGMethod method) {
    if (method instanceof WrappedTestNGMethod
        && !((WrappedTestNGMethod) method).hasDelegatedInstanceId()) {
      return null;
    }
    return instanceIdOf(method);
  }

  /** @return Only the ITestNGMethods applicable for this testClass */
  static ITestNGMethod[] filterMethods(
      @Nullable Object instance,
      @Nullable IClass testClass,
      ITestNGMethod[] methods,
      BiPredicate<ITestNGMethod, IClass> predicate) {
    List<ITestNGMethod> vResult = new ArrayList<>();
    for (ITestNGMethod tm : methods) {
      String msg;
      if ((predicate.test(tm, testClass) && isSameInstance(tm, instance))
          && !TestNgMethodUtils.containsConfigurationMethod(tm, vResult)) {
        msg = Utils.getVerbose() < 10 ? "" : "Keeping method " + tm + " for class " + testClass;
        vResult.add(tm);
      } else {
        msg =
            Utils.getVerbose() < 10 ? "" : "Filtering out method " + tm + " for class " + testClass;
      }
      Utils.log("Invoker " + Thread.currentThread().hashCode(), 10, msg);
    }
    return vResult.toArray(new ITestNGMethod[0]);
  }

  private static boolean isSameInstance(ITestNGMethod tm, @Nullable Object instance) {
    if (instance == null) {
      return true;
    }
    // A missing instance (tm null, or no instance bound yet) never matches a real one. The previous
    // form used Optional.ofNullable(tm).map(...).orElse(new Object()), which allocated a throwaway
    // Object on every call — orElse evaluates its argument eagerly even when it is not used.
    Object tmObject = tm == null ? null : tm.getInstance();
    return tmObject != null && instance.equals(tmObject);
  }

  static ITestNGMethod[] filterSetupConfigurationMethods(
      ITestNGMethod tm, ITestNGMethod[] methods) {
    List<ITestNGMethod> result = new ArrayList<>();
    for (ITestNGMethod m : methods) {
      ConfigurationMethod cm = (ConfigurationMethod) m;
      if (doesSetupMethodPassFirstTimeFilter(cm, tm) && doesConfigMethodPassGroupFilters(cm, tm)) {
        result.add(m);
      }
    }
    return result.toArray(new ITestNGMethod[0]);
  }

  static ITestNGMethod[] filterTeardownConfigurationMethods(
      ITestNGMethod tm, ITestNGMethod[] methods, boolean retrying) {
    List<ITestNGMethod> result = new ArrayList<>();
    for (ITestNGMethod m : methods) {
      ConfigurationMethod cm = (ConfigurationMethod) m;
      if (doesTeardownMethodPassLastTimeFilter(cm, tm, retrying)
          && doesConfigMethodPassGroupFilters(cm, tm)) {
        result.add(m);
      }
    }
    return result.toArray(new ITestNGMethod[0]);
  }

  /**
   * @param tm - The {@link ITestNGMethod} object which is to be tested.
   * @return - <code>true</code> if the method depends on other methods and cannot be run
   *     independently.
   */
  static boolean cannotRunMethodIndependently(ITestNGMethod tm) {
    String[] methods = tm.getMethodsDependedUpon();
    return null != methods && methods.length > 0;
  }

  /**
   * Identity of one invocation. {@code invocationCount} is the value captured when that invocation
   * started, not a fresh {@link ITestNGMethod#getCurrentInvocationCount()}. Parallel workers share
   * the counter and increment it when a sibling finishes, so reading it again at lookup can miss
   * the failure this invocation just recorded. The row index is the invocation's own, not {@link
   * ITestNGMethod#getParameterInvocationCount()}: parallel data-provider workers share that field
   * too.
   */
  static Object getMethodInvocationToken(Object instance, int invocationCount, int parameterIndex) {
    return String.format("%s+%d+%d", instance.toString(), invocationCount, parameterIndex);
  }

  /**
   * Identity of a {@code firstTimeOnly} failure. That setup runs once for the method, so every row
   * looks here. Keying it by the row that happened to run it hides the failure from the others.
   */
  static Object getSharedConfigToken(Object instance) {
    return instance.toString() + "+shared";
  }

  private static boolean doesSetupMethodPassFirstTimeFilter(
      ConfigurationMethod cm, ITestNGMethod tm) {
    if (cm.isFirstTimeOnly() && isPooledInvocationClone(tm)) {
      // This is one invocation of a parallel invocationCount; the firstTimeOnly
      // @BeforeMethod is run once around the thread pool, not inside the invocation.
      return false;
    }
    return !cm.isFirstTimeOnly() || tm.getCurrentInvocationCount() == 0;
  }

  private static boolean doesTeardownMethodPassLastTimeFilter(
      ConfigurationMethod cm, ITestNGMethod tm, boolean retrying) {
    if (cm.isLastTimeOnly() && isPooledInvocationClone(tm)) {
      // This is one invocation of a parallel invocationCount; the lastTimeOnly
      // @AfterMethod is run once around the thread pool, not inside the invocation.
      return false;
    }
    // A retry is one more invocation, even when the count has reached the invocationCount.
    return !cm.isLastTimeOnly() || (!retrying && !tm.hasMoreInvocation());
  }

  /**
   * @return {@code true} when {@code tm} is one invocation of a parallel {@code invocationCount},
   *     i.e. one of the clones {@code TestInvoker.invokePooledTestMethods} runs in its thread pool.
   *     Whatever must happen once for the whole method - running the firstTimeOnly/lastTimeOnly
   *     configuration methods, reporting an empty data provider - is handled around the pool
   *     instead of inside these invocations.
   */
  static boolean isPooledInvocationClone(ITestNGMethod tm) {
    return tm instanceof BaseTestMethod && ((BaseTestMethod) tm).skipFirstAndLastTimeOnlyConfigs();
  }

  /**
   * Records that {@code tm}, one invocation of a parallel {@code invocationCount}, ran against an
   * empty data provider. A data provider whose indices leave out each of its rows counts as empty.
   */
  static void markEmptyDataProviderSeen(ITestNGMethod tm) {
    if (tm instanceof BaseTestMethod) {
      ((BaseTestMethod) tm).setEmptyDataProviderSeen(true);
    }
  }

  /** @return {@code true} when {@code tm} recorded an empty data provider. */
  static boolean sawEmptyDataProvider(ITestNGMethod tm) {
    return tm instanceof BaseTestMethod && ((BaseTestMethod) tm).emptyDataProviderSeen();
  }

  /**
   * @return the subset of {@code methods} that are firstTimeOnly @BeforeMethod configuration
   *     methods applicable to {@code tm}. Used to run them once, as a barrier, before a parallel
   *     invocationCount thread pool starts.
   */
  static ITestNGMethod[] filterFirstTimeOnlySetupMethods(
      ITestNGMethod tm, ITestNGMethod[] methods) {
    return filterTimeOnlyConfigMethods(tm, methods, ConfigurationMethod::isFirstTimeOnly);
  }

  /**
   * @return the subset of {@code methods} that are lastTimeOnly @AfterMethod configuration methods
   *     applicable to {@code tm}. Used to run them once, as a barrier, after a parallel
   *     invocationCount thread pool completes.
   */
  static ITestNGMethod[] filterLastTimeOnlyTeardownMethods(
      ITestNGMethod tm, ITestNGMethod[] methods) {
    return filterTimeOnlyConfigMethods(tm, methods, ConfigurationMethod::isLastTimeOnly);
  }

  private static ITestNGMethod[] filterTimeOnlyConfigMethods(
      ITestNGMethod tm, ITestNGMethod[] methods, Predicate<ConfigurationMethod> timeScope) {
    List<ITestNGMethod> result = new ArrayList<>();
    for (ITestNGMethod m : methods) {
      ConfigurationMethod cm = (ConfigurationMethod) m;
      if (timeScope.test(cm) && doesConfigMethodPassGroupFilters(cm, tm)) {
        result.add(m);
      }
    }
    return result.toArray(new ITestNGMethod[0]);
  }

  private static boolean doesConfigMethodPassGroupFilters(
      ConfigurationMethod cm, ITestNGMethod tm) {
    String[] groupFilters = cm.getGroupFilters();
    if (groupFilters.length == 0) {
      return true; // no group filters means all groups accepted
    }
    String[] groups = tm.getGroups();
    if (groups.length == 0) {
      return false; // a method with no groups won't pass any filter
    }
    return !Collections.disjoint(
        new HashSet<>(Arrays.asList(groups)), new HashSet<>(Arrays.asList(groupFilters)));
  }
}
