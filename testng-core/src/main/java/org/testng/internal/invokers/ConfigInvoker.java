package org.testng.internal.invokers;

import static org.testng.internal.invokers.InvokedMethodListenerMethod.AFTER_INVOCATION;
import static org.testng.internal.invokers.InvokedMethodListenerMethod.BEFORE_INVOCATION;
import static org.testng.internal.invokers.Invoker.SAME_CLASS;

import java.lang.reflect.InvocationTargetException;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;
import org.testng.ConfigurationNotInvokedException;
import org.testng.IClass;
import org.testng.IConfigurable;
import org.testng.IConfigurationListener;
import org.testng.IInvokedMethodListener;
import org.testng.ISuiteRunnerListener;
import org.testng.ITestClass;
import org.testng.ITestContext;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.ListenerComparator;
import org.testng.Reporter;
import org.testng.SuiteRunState;
import org.testng.TestNGException;
import org.testng.annotations.IConfigurationAnnotation;
import org.testng.internal.ClassHelper;
import org.testng.internal.ConfigurationMethod;
import org.testng.internal.ConstructorOrMethod;
import org.testng.internal.IConfiguration;
import org.testng.internal.IInstanceIdentity;
import org.testng.internal.ITestResultNotifier;
import org.testng.internal.MethodHelper;
import org.testng.internal.Parameters;
import org.testng.internal.RuntimeBehavior;
import org.testng.internal.TestListenerHelper;
import org.testng.internal.TestResult;
import org.testng.internal.Utils;
import org.testng.internal.annotations.AnnotationHelper;
import org.testng.internal.thread.ThreadUtil;
import org.testng.xml.XmlClass;
import org.testng.xml.XmlSuite;

class ConfigInvoker extends BaseInvoker implements IConfigInvoker {

  /**
   * One recorded configuration failure: when it was recorded, and by which thread. An attempt that
   * retries a failed test method runs on the thread of that attempt, right after it, so "recorded
   * by my thread, before my mark" is "recorded by the attempt I retry"; what another thread
   * recorded in the meantime is not.
   */
  static final class RecordedFailure {
    final long sequence;
    final long thread;

    RecordedFailure(long sequence) {
      this.sequence = sequence;
      this.thread = Thread.currentThread().getId();
    }
  }

  /**
   * Class failures, keyed by class then instance. Each key keeps the latest record per thread: a
   * later {@link #setClassInvocationFailure(Class, Object)} on this thread must not erase a failure
   * another thread still needs a retry to see. The retry filter only asks whether any other thread
   * recorded, or this thread recorded after the mark, so one record per thread is enough.
   */
  private final Map<Class<?>, Map<Object, Map<Long, RecordedFailure>>> m_classInvocationResults =
      new ConcurrentHashMap<>();

  /** Test methods whose configuration methods have failed, by invocation token. */
  protected final Map<ITestNGMethod, Map<Object, RecordedFailure>> m_methodInvocationResults =
      new ConcurrentHashMap<>();

  /**
   * Numbers every recorded failure, so that a caller can ask about the failures recorded after a
   * given point only. See {@link #currentFailureMark()}.
   */
  private final AtomicLong m_failureSequence = new AtomicLong();

  private final boolean m_continueOnFailedConfiguration;
  private boolean m_hasTestTagLevelFailures = false;
  /**
   * Test classes whose {@code @BeforeClass} failed, with the instance that failed. The flags that
   * pick which configuration list {@link #canIgnoreConfigFailure(IClass, ITestNGMethod, Object)}
   * scans are keyed by the class and instance under test, not the declaring type of the
   * configuration method: an interface default, a shared superclass, or a sibling {@code @Factory}
   * instance must not decide another class or instance's lookup.
   */
  private final Map<Class<?>, Set<Object>> m_classesWithClassLevelFailures =
      new ConcurrentHashMap<>();
  /** Test classes whose {@code @BeforeMethod} failed, with the instance that failed. */
  private final Map<Class<?>, Set<Object>> m_classesWithTestMethodLevelFailures =
      new ConcurrentHashMap<>();

  /** Group failures. Must be synced as the Invoker is accessed concurrently. */
  private final Map<String, RecordedFailure> m_beforegroupsFailures = new ConcurrentHashMap<>();

  /**
   * firstTimeOnly @BeforeMethod gates, keyed on the configuration, the test method and the test
   * instance. The worker that claims a gate invokes that configuration; every other worker waits
   * until that invocation has finished (success or failure) before it continues. Parallel
   * data-provider workers share the same ITestNGMethod, so a set-only claim would let them start
   * the test while the firstTimeOnly method is still running.
   */
  private final ConcurrentHashMap<Object, FirstTimeOnlyGate> m_firstTimeOnlyGates =
      new ConcurrentHashMap<>();

  /**
   * Runs after a method-level configuration failure is recorded, before the invocation looks that
   * record up. Null in production. A test sets it to move the shared invocation count in that
   * window, which user code cannot reach: listeners fire before the record, and the lookup is the
   * next thing the invoker does.
   */
  static volatile @Nullable Consumer<ITestNGMethod> afterMethodFailureRecorded;

  private final IConfigurationListener internalConfigurationListener;

  public ConfigInvoker(
      ITestResultNotifier notifier,
      Collection<IInvokedMethodListener> invokedMethodListeners,
      ITestContext testContext,
      SuiteRunState suiteState,
      IConfiguration configuration,
      IConfigurationListener internalConfigurationListener,
      ISuiteRunnerListener suiteRunner) {
    super(notifier, invokedMethodListeners, testContext, suiteState, configuration, suiteRunner);
    this.m_continueOnFailedConfiguration =
        testContext.getSuite().getXmlSuite().getConfigFailurePolicy()
            == XmlSuite.FailurePolicy.CONTINUE;
    this.internalConfigurationListener = internalConfigurationListener;
  }

  @Override
  public IConfiguration getConfiguration() {
    return this.m_configuration;
  }

  /**
   * @return false if this class has successfully run all its @Configuration method or true if at
   *     least one of these methods failed.
   */
  @Override
  public boolean hasConfigurationFailureFor(
      @Nullable ITestNGMethod testNGMethod,
      String[] groups,
      IClass testClass,
      @Nullable Object instance) {
    return hasConfigurationFailureFor(
        null, testNGMethod, groups, testClass, instance, NO_IGNORED_FAILURES);
  }

  @Override
  public long currentFailureMark() {
    return m_failureSequence.get();
  }

  @Override
  public boolean hasConfigurationFailureFor(
      @Nullable ITestNGMethod configMethod,
      @Nullable ITestNGMethod testNGMethod,
      String[] groups,
      IClass testClass,
      @Nullable Object instance,
      long ignoredFailureMark) {
    return hasConfigurationFailureFor(
        configMethod,
        testNGMethod,
        groups,
        testClass,
        instance,
        ignoredFailureMark,
        testNGMethod == null ? 0 : testNGMethod.getParameterInvocationCount(),
        testNGMethod == null ? 0 : testNGMethod.getCurrentInvocationCount());
  }

  boolean hasConfigurationFailureFor(
      @Nullable ITestNGMethod configMethod,
      @Nullable ITestNGMethod testNGMethod,
      String[] groups,
      IClass testClass,
      @Nullable Object instance,
      long ignoredFailureMark,
      int parameterIndex,
      int invocationCount) {
    boolean result = false;

    Class<?> cls = testClass.getRealClass();

    if (m_suiteState.isFailed()) {
      // if there were suite level failures, then short circuit here itself and report them.
      return true;
    }

    boolean annotationFound = canIgnoreConfigFailure(testClass, configMethod, instance);
    boolean hasConfigurationFailures = classConfigurationFailed(cls, instance, ignoredFailureMark);
    if (hasConfigurationFailures) {
      if (annotationFound) {
        // We were told to ignore failures via the annotation.
        return false;
      }
      if (m_continueOnFailedConfiguration) {
        Map<Object, Map<Long, RecordedFailure>> failures = getInvocationResults(testClass);
        result = isRecordedFor(failures, instance, ignoredFailureMark);
      } else {
        result = true;
      }
      return result;
    }
    // if method is BeforeClass, currentTestMethod will be null
    if ((m_continueOnFailedConfiguration || annotationFound) && hasConfigFailure(testNGMethod)) {
      // hasConfigFailure() is false for a null method, and a set of arguments that carries a test
      // method carries its instance too, so both are present on this branch.
      Object tokenInstance = Objects.requireNonNull(instance);
      Object key =
          TestNgMethodUtils.getMethodInvocationToken(
              tokenInstance, invocationCount, parameterIndex);
      Map<Object, RecordedFailure> recorded =
          Objects.requireNonNull(m_methodInvocationResults.get(testNGMethod));
      result =
          isRecordedAfter(recorded.get(key), ignoredFailureMark)
              || isRecordedAfter(
                  recorded.get(TestNgMethodUtils.getSharedConfigToken(tokenInstance)),
                  ignoredFailureMark);
    } else if (!(m_continueOnFailedConfiguration || annotationFound)) {
      for (Map.Entry<Class<?>, Map<Object, Map<Long, RecordedFailure>>> entry :
          m_classInvocationResults.entrySet()) {
        if (entry.getKey().isAssignableFrom(cls)
            && isRecordedFor(entry.getValue(), instance, ignoredFailureMark)) {
          result = true;
          break;
        }
      }
    }

    // check if there are failed @BeforeGroups
    for (String group : groups) {
      if (isRecordedAfter(m_beforegroupsFailures.get(group), ignoredFailureMark)) {
        result = true;
        break;
      }
    }
    return result;
  }

  /**
   * Answers whether a record counts for the caller. A null is no record at all. A record counts
   * unless it was made before the caller's mark by the caller's own thread: that is what the
   * attempt the caller retries recorded, and nothing else -- another thread's record in the same
   * window is not the caller's doing, and counts.
   *
   * @return true if {@code failure} is a recorded failure that the caller did not ask to ignore
   */
  private static boolean isRecordedAfter(
      @Nullable RecordedFailure failure, long ignoredFailureMark) {
    return failure != null
        && (failure.sequence > ignoredFailureMark
            || failure.thread != Thread.currentThread().getId());
  }

  /**
   * @return whether any of {@code failures} is a recorded failure that the caller did not ask to
   *     ignore. A null or empty collection is no record at all.
   */
  private static boolean isRecordedAfterAny(
      @Nullable Collection<RecordedFailure> failures, long ignoredFailureMark) {
    if (failures == null) {
      return false;
    }
    for (RecordedFailure failure : failures) {
      if (isRecordedAfter(failure, ignoredFailureMark)) {
        return true;
      }
    }
    return false;
  }

  /**
   * @return whether {@code failures} holds a record for {@code key} that the caller did not ask to
   *     ignore. A null key is never recorded; the map cannot be asked about one.
   */
  private static boolean isRecordedFor(
      Map<Object, Map<Long, RecordedFailure>> failures,
      @Nullable Object key,
      long ignoredFailureMark) {
    return key != null && isRecordedAfterAny(recordsOf(failures.get(key)), ignoredFailureMark);
  }

  private static @Nullable Collection<RecordedFailure> recordsOf(
      @Nullable Map<Long, RecordedFailure> byThread) {
    return byThread == null ? null : byThread.values();
  }

  /**
   * Filter all the beforeGroups methods and invoke only those that apply to the current test method
   *
   * @param arguments - A {@link GroupConfigMethodArguments} object.
   */
  @Override
  public void invokeBeforeGroupsConfigurations(GroupConfigMethodArguments arguments) {
    String[] groups = arguments.getTestMethod().getGroups();

    ITestNGMethod[] beforeMethodsArray =
        arguments
            .getGroupMethods()
            .getBeforeGroupMethodsForGroup(groups)
            .toArray(new ITestNGMethod[0]);

    //
    // Invoke the right groups methods
    //
    if (beforeMethodsArray.length > 0) {
      ITestNGMethod[] filteredConfigurations =
          Arrays.stream(beforeMethodsArray)
              .filter(ConfigInvoker::isGroupLevelConfigurationMethod)
              .toArray(ITestNGMethod[]::new);
      if (filteredConfigurations.length != 0) {
        // don't pass the IClass or the instance as the method may be external
        // the invocation must be similar to @BeforeTest/@BeforeSuite
        ConfigMethodArguments configMethodArguments =
            new ConfigMethodArguments.Builder()
                .usingConfigMethodsAs(filteredConfigurations)
                .forSuite(arguments.getSuite())
                .usingParameters(arguments.getParameters())
                .usingInstance(arguments.getInstance())
                .forTestMethod(arguments.getTestMethod())
                .build();
        invokeConfigurations(configMethodArguments);
      }
    }

    //
    // Remove them so they don't get run again
    //
    arguments.getGroupMethods().removeBeforeGroups(groups);
  }

  private static boolean isGroupLevelConfigurationMethod(ITestNGMethod itm) {
    return itm.hasBeforeGroupsConfiguration() || itm.hasAfterGroupsConfiguration();
  }

  @Override
  public void invokeAfterGroupsConfigurations(GroupConfigMethodArguments arguments) {
    // Skip this if the current method doesn't belong to any group
    // (only a method that belongs to a group can trigger the invocation
    // of afterGroups methods)
    if (arguments.getTestMethod().getGroups().length == 0) {
      return;
    }

    // Got our afterMethods, invoke them
    Set<String> filteredGroups = new HashSet<>();
    ITestNGMethod[] filteredConfigurations =
        arguments.getGroupMethods().getAfterGroupMethods(arguments.getTestMethod()).stream()
            .peek(t -> filteredGroups.addAll(Arrays.asList(t.getGroups())))
            .filter(ConfigInvoker::isGroupLevelConfigurationMethod)
            .toArray(ITestNGMethod[]::new);
    if (filteredConfigurations.length != 0) {
      // don't pass the IClass or the instance as the method may be external
      // the invocation must be similar to @BeforeTest/@BeforeSuite
      ConfigMethodArguments configMethodArguments =
          new ConfigMethodArguments.Builder()
              .usingConfigMethodsAs(filteredConfigurations)
              .forSuite(arguments.getSuite())
              .usingParameters(arguments.getParameters())
              .usingInstance(arguments.getInstance())
              .forTestMethod(arguments.getTestMethod())
              .build();

      invokeConfigurations(configMethodArguments);
    }

    // Remove the groups so they don't get run again
    arguments.getGroupMethods().removeAfterGroups(filteredGroups);
  }

  @Override
  public void invokeConfigurations(ConfigMethodArguments arguments) {
    if (arguments.getConfigMethods().length == 0) {
      log(5, "No configuration methods found");
      return;
    }

    ITestNGMethod[] methods =
        TestNgMethodUtils.filterMethods(
            null, arguments.getTestClass(), arguments.getConfigMethods(), SAME_CLASS);
    Object[] parameters = new Object[] {};
    // GITHUB-2448. The configurations of this call that failed or were skipped, so a teardown that
    // bypasses earlier failures still honours its own dependsOnMethods.
    Set<ITestNGMethod> notPassed = new HashSet<>();

    for (ITestNGMethod tm : methods) {
      if (null == arguments.getTestClass()) {
        arguments.setTestClass(Utils.requireTestClassOf(tm));
      }
      // Defaulted just above, so it is set from here on.
      IClass testClass = Objects.requireNonNull(arguments.getTestClass());

      ITestResult testResult = TestResult.newContextAwareTestResult(tm, m_testContext);
      testResult.setStatus(ITestResult.STARTED);

      IConfigurationAnnotation configurationAnnotation = null;
      FirstTimeOnlyGate ownedGate = null;
      try {
        Object inst = tm.getInstance();
        if (inst == null) {
          inst = arguments.getInstance();
        }
        // Either the configuration method carries its own instance or the caller supplied one.
        Class<?> objectClass = Objects.requireNonNull(inst).getClass();
        ConstructorOrMethod method = tm.getConstructorOrMethod();

        // Only run the configuration if
        // - the test is enabled and
        // - the Configuration method belongs to the same class or a parent
        configurationAnnotation = AnnotationHelper.findConfiguration(annotationFinder(), method);
        boolean canProcessMethod =
            MethodHelper.isEnabled(objectClass, annotationFinder())
                || MethodHelper.isAlwaysRun(configurationAnnotation);
        if (!canProcessMethod) {
          log(
              3,
              "Skipping "
                  + Utils.detailedMethodName(tm, true)
                  + " because "
                  + objectClass.getName()
                  + " is not enabled");
          continue;
        }
        if (!MethodHelper.isEnabled(configurationAnnotation)) {
          log(3, "Skipping " + Utils.detailedMethodName(tm, true) + " because it is not enabled");
          // GITHUB-2448. A disabled configuration did not pass, so a method depending on it must
          // not run either.
          notPassed.add(tm);
          continue;
        }
        // GITHUB-1622. The guard is a field read, so it comes before the map walks.
        boolean bypassesFailures =
            MethodHelper.canBypassConfigurationFailure(tm, configurationAnnotation);
        if (bypassesFailures
            ? dependsOnAnyOf(tm, methods, notPassed)
            : hasConfigurationFailureFor(
                tm,
                arguments.getTestMethod(),
                tm.getGroups(),
                testClass,
                arguments.getInstance(),
                arguments.getIgnoredFailureMark(),
                arguments.getParametersIndex(),
                arguments.getInvocationCount())) {
          log(3, "Skipping " + Utils.detailedMethodName(tm, true));
          InvokedMethod invokedMethod =
              m_configuration.alwaysRunListeners()
                  ? new InvokedMethod(System.currentTimeMillis(), testResult)
                  : null;
          // Set test result as 'SKIP' in 'beforeConfiguration' & 'beforeInvocation' if
          // config method is skip.
          testResult.setStatus(ITestResult.SKIP);
          testResult.setThrowable(ExceptionUtils.getExceptionDetails(m_testContext, inst));
          runConfigurationListeners(testResult, arguments.getTestMethod(), true /* before */);
          if (invokedMethod != null) {
            runInvokedMethodListeners(BEFORE_INVOCATION, invokedMethod, testResult);
          }
          testResult.setEndMillis(testResult.getStartMillis());
          if (invokedMethod != null) {
            runInvokedMethodListeners(AFTER_INVOCATION, invokedMethod, testResult);
          }
          // A skipped setup marks what it would have set up, so the tests that need it are
          // skipped too. It is not a failure, though: the level flags that decide where a later
          // class looks for ignoreFailure move for a failure only.
          recordConfigurationInvocationFailed(
              tm,
              testClass,
              Objects.requireNonNull(
                  configurationAnnotation,
                  "a configuration method always carries a @Before/@After annotation"),
              arguments.getTestMethod(),
              arguments.getInstance(),
              arguments.getSuite(),
              /* failed= */ false,
              arguments.getParametersIndex(),
              arguments.getInvocationCount());
          runConfigurationListeners(testResult, arguments.getTestMethod(), false /* after */);
          continue;
        }

        if (isConfigMethodEligibleForScrutiny(tm) && arguments.getTestMethod() != null) {
          ownedGate = claimFirstTimeOnlyExecution(tm, arguments.getTestMethod());
          if (ownedGate == null) {
            continue;
          }
        }

        log(3, "Invoking " + Utils.detailedMethodName(tm, true));

        parameters =
            Parameters.createConfigurationParameters(
                tm.getConstructorOrMethod().requireMethod(),
                arguments.getParameters(),
                arguments.getParameterValues(),
                arguments.getTestMethod(),
                annotationFinder(),
                arguments.getSuite(),
                m_testContext,
                arguments.getTestMethodResult());
        testResult.setParameters(parameters);

        runConfigurationListeners(testResult, arguments.getTestMethod(), true /* before */);

        Object newInstance = computeInstance(arguments.getInstance(), inst, tm);
        invokeConfigurationMethod(newInstance, tm, parameters, testResult);
        copyAttributesFromNativelyInjectedTestResult(parameters, arguments.getTestMethodResult());
        runConfigurationListeners(testResult, arguments.getTestMethod(), false /* after */);
        if (testResult.getStatus() == ITestResult.SKIP) {
          Throwable t = testResult.getThrowable();
          if (t != null) {
            throw t;
          }
        }
      } catch (Throwable ex) {
        handleConfigurationFailure(
            ex,
            tm,
            testResult,
            configurationAnnotation,
            arguments.getTestMethod(),
            arguments.getInstance(),
            arguments.getSuite(),
            arguments.getParametersIndex(),
            arguments.getInvocationCount());
        copyAttributesFromNativelyInjectedTestResult(parameters, arguments.getTestMethodResult());
      } finally {
        if (testResult.getStatus() == ITestResult.FAILURE
            || testResult.getStatus() == ITestResult.SKIP) {
          notPassed.add(tm);
        }
        if (ownedGate != null) {
          ownedGate.complete();
        }
      }
    } // for methods
  }

  /**
   * GITHUB-2448. Whether {@code tm} names, through {@code dependsOnMethods}, one of the {@code
   * notPassed} configurations of the same call.
   */
  private static boolean dependsOnAnyOf(
      ITestNGMethod tm, ITestNGMethod[] methods, Set<ITestNGMethod> notPassed) {
    if (notPassed.isEmpty() || tm.getMethodsDependedUpon().length == 0) {
      return false;
    }
    return Arrays.stream(MethodHelper.findDependedUponMethods(tm, methods))
        .anyMatch(notPassed::contains);
  }

  /** Effectively invokes a configuration method on all passed in instances. */
  // TODO: Change this method to be more like invokeMethod() so that we can handle calls to {@code
  // IInvokedMethodListener} better.
  private void invokeConfigurationMethod(
      Object targetInstance, ITestNGMethod tm, Object[] params, ITestResult testResult)
      throws InvocationTargetException, IllegalAccessException {
    // Mark this method with the current thread id
    tm.setId(ThreadUtil.currentThreadInfo());

    InvokedMethod invokedMethod = new InvokedMethod(System.currentTimeMillis(), testResult);

    runInvokedMethodListeners(BEFORE_INVOCATION, invokedMethod, testResult);

    if (tm instanceof IInvocationStatus) {
      ((IInvocationStatus) tm).setInvokedAt(invokedMethod.getDate());
    }
    if (testResult.getStatus() == ITestResult.SKIP) {
      // There was a skip marked by the listener invocation.
      testResult.setEndMillis(System.currentTimeMillis());
      Reporter.setCurrentTestResult(testResult);
      runInvokedMethodListeners(AFTER_INVOCATION, invokedMethod, testResult);

      Reporter.setCurrentTestResult(null);
      return;
    }
    try {
      Reporter.setCurrentTestResult(testResult);
      ConstructorOrMethod method = tm.getConstructorOrMethod();

      IConfigurable configurableInstance = computeConfigurableInstance(method, targetInstance);
      if (RuntimeBehavior.isDryRun()) {
        testResult.setStatus(ITestResult.SUCCESS);
        return;
      }
      boolean willfullyIgnored = false;
      if (configurableInstance != null) {
        willfullyIgnored =
            !MethodInvocationHelper.invokeConfigurable(
                targetInstance, params, configurableInstance, method.requireMethod(), testResult);
      } else {
        MethodInvocationHelper.invokeMethodConsideringTimeout(
            tm, method, targetInstance, params, testResult, m_configuration);
      }
      boolean testStatusRemainedUnchanged = testResult.isNotRunning();
      boolean throwException = !RuntimeBehavior.ignoreCallbackInvocationSkips();
      if (throwException
          && configurableInstance != null
          && willfullyIgnored
          && testStatusRemainedUnchanged) {
        throw new ConfigurationNotInvokedException(tm);
      }
      testResult.setStatus(ITestResult.SUCCESS);
    } catch (ConfigurationNotInvokedException
        | InvocationTargetException
        | IllegalAccessException ex) {
      throwConfigurationFailure(testResult, ex);
      testResult.setStatus(ITestResult.FAILURE);
      throw ex;
    } catch (Throwable ex) {
      throwConfigurationFailure(testResult, ex);
      testResult.setStatus(ITestResult.FAILURE);
      throw new TestNGException(ex);
    } finally {
      testResult.setEndMillis(System.currentTimeMillis());
      Reporter.setCurrentTestResult(testResult);
      runInvokedMethodListeners(AFTER_INVOCATION, invokedMethod, testResult);
      Reporter.setCurrentTestResult(null);
    }
  }

  private void throwConfigurationFailure(ITestResult testResult, Throwable ex) {
    testResult.setStatus(ITestResult.FAILURE);
    testResult.setThrowable(ex.getCause() == null ? ex : ex.getCause());
  }

  private @Nullable IConfigurable computeConfigurableInstance(
      ConstructorOrMethod method, Object targetInstance) {
    return IConfigurable.class.isAssignableFrom(method.getDeclaringClass())
        ? (IConfigurable) targetInstance
        : m_configuration.getConfigurable();
  }

  private void runConfigurationListeners(
      ITestResult tr, @Nullable ITestNGMethod tm, boolean before) {
    ListenerComparator comparator = m_configuration.getListenerComparator();
    if (before) {
      TestListenerHelper.runPreConfigurationListeners(
          tr,
          tm,
          m_notifier.getConfigurationListeners(),
          internalConfigurationListener,
          comparator);
    } else {
      TestListenerHelper.runPostConfigurationListeners(
          tr,
          tm,
          m_notifier.getConfigurationListeners(),
          internalConfigurationListener,
          comparator);
    }
  }

  /** Marks the current <code>TestResult</code> as skipped and invokes the listeners. */
  private void handleConfigurationSkip(
      ITestNGMethod tm,
      ITestResult testResult,
      IConfigurationAnnotation annotation,
      @Nullable ITestNGMethod currentTestMethod,
      @Nullable Object instance,
      XmlSuite suite,
      boolean failed,
      int parameterIndex,
      int invocationCount) {
    recordConfigurationInvocationFailed(
        tm,
        testResult.getTestClass(),
        annotation,
        currentTestMethod,
        instance,
        suite,
        failed,
        parameterIndex,
        invocationCount);
    testResult.setStatus(ITestResult.SKIP);
    runConfigurationListeners(testResult, currentTestMethod, false /* after */);
  }

  private boolean hasConfigFailure(@Nullable ITestNGMethod currentTestMethod) {
    return currentTestMethod != null && m_methodInvocationResults.containsKey(currentTestMethod);
  }

  private void handleConfigurationFailure(
      Throwable ite,
      ITestNGMethod tm,
      ITestResult testResult,
      @Nullable IConfigurationAnnotation annotation,
      @Nullable ITestNGMethod currentTestMethod,
      @Nullable Object instance,
      XmlSuite suite,
      int parameterIndex,
      int invocationCount) {
    Throwable cause = ite.getCause() != null ? ite.getCause() : ite;

    if (isSkipExceptionAndSkip(cause)) {
      testResult.setThrowable(cause);
      handleConfigurationSkip(
          tm,
          testResult,
          Objects.requireNonNull(annotation),
          currentTestMethod,
          instance,
          suite,
          /* failed= */ true,
          parameterIndex,
          invocationCount);
      return;
    }
    Utils.log(
        "",
        3,
        "Failed to invoke configuration method "
            + tm.getQualifiedName()
            + ":"
            + cause.getMessage());
    handleException(cause, tm, testResult, 1);
    testResult.setStatus(ITestResult.FAILURE);
    runConfigurationListeners(testResult, currentTestMethod, false /* after */);

    //
    // If in TestNG mode, need to take a look at the annotation to figure out
    // what kind of @Configuration method we're dealing with
    //
    if (null != annotation) {
      recordConfigurationInvocationFailed(
          tm,
          testResult.getTestClass(),
          annotation,
          currentTestMethod,
          instance,
          suite,
          /* failed= */ true,
          parameterIndex,
          invocationCount);
    }
  }

  private static boolean isConfigMethodEligibleForScrutiny(ITestNGMethod tm) {
    if (!tm.isBeforeMethodConfiguration()) {
      return false;
    }
    if (!(tm instanceof ConfigurationMethod)) {
      return false;
    }
    ConfigurationMethod cfg = (ConfigurationMethod) tm;
    return cfg.isFirstTimeOnly();
  }

  /**
   * Claims a firstTimeOnly configuration so this worker invokes it, or waits until the owner has
   * finished. Non-firstTimeOnly methods return {@code null} and should still run.
   *
   * @return the gate this worker must complete, or {@code null} when this worker should not invoke
   */
  private @Nullable FirstTimeOnlyGate claimFirstTimeOnlyExecution(
      ITestNGMethod config, ITestNGMethod testMethod) {
    if (!isConfigMethodEligibleForScrutiny(config)) {
      return null;
    }
    FirstTimeOnlyGate gate =
        m_firstTimeOnlyGates.computeIfAbsent(
            firstTimeOnlyKey(config, testMethod), key -> new FirstTimeOnlyGate());
    if (gate.tryClaim()) {
      return gate;
    }
    gate.awaitQuietly();
    return null;
  }

  private static Object firstTimeOnlyKey(ITestNGMethod config, ITestNGMethod testMethod) {
    return Arrays.asList(
        config.getQualifiedName(),
        Arrays.asList(config.getParameterTypes()),
        testMethod.getQualifiedName(),
        Arrays.asList(testMethod.getParameterTypes()),
        IInstanceIdentity.getInstanceId(testMethod));
  }

  /** One-shot barrier for a firstTimeOnly configuration on a given test instance. */
  private static final class FirstTimeOnlyGate {
    private final AtomicBoolean claimed = new AtomicBoolean();
    private final CountDownLatch done = new CountDownLatch(1);

    private boolean tryClaim() {
      return claimed.compareAndSet(false, true);
    }

    private void awaitQuietly() {
      boolean interrupted = false;
      try {
        while (true) {
          try {
            done.await();
            return;
          } catch (InterruptedException handled) {
            interrupted = true;
          }
        }
      } finally {
        if (interrupted) {
          Thread.currentThread().interrupt();
        }
      }
    }

    private void complete() {
      done.countDown();
    }
  }

  /** @return true if this class or a parent class failed to initialize. */
  private boolean classConfigurationFailed(
      Class<?> cls, @Nullable Object instance, long ignoredFailureMark) {
    return m_classInvocationResults.entrySet().stream()
        .anyMatch(
            classSetEntry -> {
              Map<Object, Map<Long, RecordedFailure>> obj = classSetEntry.getValue();
              Class<?> c = classSetEntry.getKey();
              boolean containsBeforeTestOrBeforeSuiteFailure =
                  isRecordedAfterAny(recordsOf(obj.get(NULL_OBJECT)), ignoredFailureMark);
              boolean containsInstanceFailure = isRecordedFor(obj, instance, ignoredFailureMark);
              boolean containsAnyFailure =
                  obj.values().stream()
                      .anyMatch(recs -> isRecordedAfterAny(recs.values(), ignoredFailureMark));
              return c == cls && containsAnyFailure
                  || c.isAssignableFrom(cls)
                      && (containsInstanceFailure || containsBeforeTestOrBeforeSuiteFailure);
            });
  }

  private static void copyAttributesFromNativelyInjectedTestResult(
      Object[] source, @Nullable ITestResult target) {
    if (source == null || target == null) {
      return;
    }
    Arrays.stream(source)
        .filter(each -> each instanceof ITestResult)
        .findFirst()
        .ifPresent(eachSource -> TestResult.copyAttributes((ITestResult) eachSource, target));
  }

  private void setMethodInvocationFailure(
      @Nullable ITestNGMethod method,
      @Nullable Object instance,
      int parameterIndex,
      int invocationCount) {
    if (method == null) {
      return;
    }
    Map<Object, RecordedFailure> instances =
        m_methodInvocationResults.computeIfAbsent(method, k -> new ConcurrentHashMap<>());
    // Both come from one set of arguments, and a set that carries a test method carries its
    // instance too, so a non-null method means a non-null instance.
    Object tokenInstance = Objects.requireNonNull(instance);
    instances.put(
        TestNgMethodUtils.getMethodInvocationToken(tokenInstance, invocationCount, parameterIndex),
        newRecordedFailure());
    Consumer<ITestNGMethod> hook = afterMethodFailureRecorded;
    if (hook != null) {
      hook.accept(method);
    }
  }

  private void setSharedConfigFailure(ITestNGMethod method, Object instance) {
    m_methodInvocationResults
        .computeIfAbsent(method, k -> new ConcurrentHashMap<>())
        .put(TestNgMethodUtils.getSharedConfigToken(instance), newRecordedFailure());
  }

  private void setClassInvocationFailure(Class<?> clazz, @Nullable Object instance) {
    Map<Object, Map<Long, RecordedFailure>> instances =
        m_classInvocationResults.computeIfAbsent(clazz, k -> new ConcurrentHashMap<>());
    Object objectToAdd = instance == null ? NULL_OBJECT : instance;
    instances
        .computeIfAbsent(objectToAdd, k -> new ConcurrentHashMap<>())
        .put(Thread.currentThread().getId(), newRecordedFailure());
  }

  /**
   * Records what a configuration method that did not run leaves behind: the class, test method or
   * groups it would have set up, so that what needs it is skipped.
   *
   * @param failed true if the method failed, or skipped itself with a {@link
   *     org.testng.SkipException}; false if it was skipped for an earlier failure. Only a failure
   *     moves the level flags {@link #canIgnoreConfigFailure(IClass, ITestNGMethod, Object)} reads:
   *     a skip in one class must not change where a later class looks for {@code ignoreFailure}.
   */
  private void recordConfigurationInvocationFailed(
      ITestNGMethod tm,
      IClass testClass,
      IConfigurationAnnotation annotation,
      @Nullable ITestNGMethod currentTestMethod,
      @Nullable Object instance,
      XmlSuite suite,
      boolean failed,
      int parameterIndex,
      int invocationCount) {
    // If beforeTestClass or afterTestClass failed, mark either the config method's
    // entire class as failed, or the class under tests as failed, depending on
    // the configuration failure policy
    if (annotation.getBeforeTestClass() || annotation.getAfterTestClass()) {
      // tm is the configuration method, and currentTestMethod is null for BeforeClass
      // methods, so we need testClass
      Class<?> clazzToUse = tm.getRealClass();
      if (m_continueOnFailedConfiguration || annotation.isIgnoreFailure()) {
        clazzToUse = testClass.getRealClass();
      }
      setClassInvocationFailure(clazzToUse, instance);
      if (failed && annotation.getBeforeTestClass()) {
        markLevelFailure(m_classesWithClassLevelFailures, testClass.getRealClass(), instance);
      }
    }

    // If before/afterTestMethod failed, mark either the config method's entire
    // class as failed, or just the current test method as failed, depending on
    // the configuration failure policy
    else if (annotation.getBeforeTestMethod() || annotation.getAfterTestMethod()) {
      if (m_continueOnFailedConfiguration || canIgnoreConfigFailure(tm)) {
        setMethodInvocationFailure(currentTestMethod, instance, parameterIndex, invocationCount);
        // A skip after an earlier row-specific failure is not itself a shared failure. Recording
        // one here would make every other row skip under CONTINUE.
        if (failed
            && instance != null
            && currentTestMethod != null
            && tm instanceof ConfigurationMethod
            && ((ConfigurationMethod) tm).isFirstTimeOnly()) {
          setSharedConfigFailure(currentTestMethod, instance);
        }
      } else {
        setClassInvocationFailure(tm.getRealClass(), instance);
      }
      if (failed && annotation.getBeforeTestMethod()) {
        markLevelFailure(m_classesWithTestMethodLevelFailures, testClass.getRealClass(), instance);
      }
    }

    // If beforeSuite or afterSuite failed, mark *all* the classes as failed
    // for configurations.  At this point, the entire Suite is screwed
    else if (annotation.getBeforeSuite() || annotation.getAfterSuite()) {
      m_suiteState.failed();
    }

    // beforeTest or afterTest:  mark all the classes in the same
    // <test> stanza as failed for configuration
    else if (annotation.getBeforeTest() || annotation.getAfterTest()) {
      setClassInvocationFailure(tm.getRealClass(), instance);
      XmlClass[] classes = ClassHelper.findClassesInSameTest(tm.getRealClass(), suite);
      for (XmlClass xmlClass : classes) {
        setClassInvocationFailure(xmlClass.getSupportClass(), instance);
      }
      if (failed && annotation.getBeforeTest()) {
        m_hasTestTagLevelFailures = true;
      }
    }
    String[] beforeGroups = annotation.getBeforeGroups();
    for (String group : beforeGroups) {
      m_beforegroupsFailures.put(group, newRecordedFailure());
    }
  }

  private static Object computeInstance(@Nullable Object instance, Object inst, ITestNGMethod tm) {
    if (instance == null
        || !tm.getConstructorOrMethod().getDeclaringClass().isAssignableFrom(instance.getClass())) {
      return inst;
    }
    return instance;
  }

  private RecordedFailure newRecordedFailure() {
    return new RecordedFailure(m_failureSequence.incrementAndGet());
  }

  private Map<Object, Map<Long, RecordedFailure>> getInvocationResults(IClass testClass) {
    Class<?> cls = testClass.getRealClass();
    Map<Object, Map<Long, RecordedFailure>> set = null;
    // We need to continuously search till either our Set is not null (or) till we reached
    // Object class because it is very much possible that the test method is residing in a child
    // class
    // and maybe the parent method has configuration methods which may have had a failure
    // So lets walk up the inheritance tree until either we find failures or till we
    // reached the Object class.
    while (!cls.equals(Object.class)) {
      set = m_classInvocationResults.get(cls);
      if (set != null) {
        break;
      }
      cls = cls.getSuperclass();
    }
    if (set == null) {
      // This should never happen because we have walked up all the way till Object class
      // and yet found no failures, but our logic indicates that there was a failure somewhere up
      // the
      // inheritance order. We don't know what to do at this point.
      throw new IllegalStateException("No failure logs for " + testClass.getRealClass());
    }
    return set;
  }

  private static boolean canIgnoreConfigFailure(ITestNGMethod method) {
    if (method == null) {
      return false;
    }
    return method.isIgnoreFailure();
  }

  private boolean canIgnoreConfigFailure(
      IClass testClass, @Nullable ITestNGMethod configMethod, @Nullable Object instance) {
    boolean instanceMatch = testClass instanceof ITestClass;
    if (!instanceMatch) {
      return false;
    }
    ITestClass tc = (ITestClass) testClass;
    Class<?> realClass = tc.getRealClass();
    boolean hasTestMethodLevelFailures =
        hasLevelFailure(m_classesWithTestMethodLevelFailures, realClass, instance);
    boolean hasClassLevelFailures =
        hasLevelFailure(m_classesWithClassLevelFailures, realClass, instance);
    ITestNGMethod[] methods = new ITestNGMethod[] {};
    if (configMethod == null) { // We are dealing with a test method that is doing the checking
      // First check if there were any @BeforeMethods that had the isIgnoreFailure flag.
      if (hasTestMethodLevelFailures) {
        methods = tc.getBeforeTestMethods();
      } else if (hasClassLevelFailures) {
        // If no @BeforeMethod were found, then we move to @BeforeClass
        methods = tc.getBeforeClassMethods();
      } else if (m_hasTestTagLevelFailures) {
        // If no @BeforeClass were found, then we move to @BeforeTest
        methods = tc.getBeforeTestConfigurationMethods();
      }
    } else { // We are dealing with a config method that is doing the checking
      // First check if there were any @BeforeTest that had the isIgnoreFailure flag.
      if (m_hasTestTagLevelFailures) {
        methods = tc.getBeforeTestConfigurationMethods();
      } else if (hasClassLevelFailures) {
        // if no @BeforeTest were found, then we move to @BeforeClass
        methods = tc.getBeforeClassMethods();
      } else if (hasTestMethodLevelFailures) {
        // if no @BeforeClass were found, then we move to @BeforeMethod
        methods = tc.getBeforeTestMethods();
      }
    }
    return Arrays.stream(methods).anyMatch(ITestNGMethod::isIgnoreFailure);
  }

  private void markLevelFailure(
      Map<Class<?>, Set<Object>> levels, Class<?> cls, @Nullable Object instance) {
    Object key = instance == null ? NULL_OBJECT : instance;
    levels.computeIfAbsent(cls, ignored -> ConcurrentHashMap.newKeySet()).add(key);
  }

  private boolean hasLevelFailure(
      Map<Class<?>, Set<Object>> levels, Class<?> cls, @Nullable Object instance) {
    Set<Object> keys = levels.get(cls);
    if (keys == null) {
      return false;
    }
    if (keys.contains(NULL_OBJECT)) {
      return true;
    }
    return instance != null && keys.contains(instance);
  }
}
