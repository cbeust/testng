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
   * One recorded configuration failure. It keeps when the failure was recorded, as a sequence
   * number, and which thread recorded it. A retry of a failed test method runs on the thread of the
   * attempt that it retries, right after that attempt. So a record that this thread made before the
   * mark of the retry comes from the attempt that it retries. A record from another thread does
   * not.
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
   * The configuration failures of the classes, by class, then by instance, then by thread. Each
   * thread keeps only its latest record. So a later {@link #setClassInvocationFailure(Class,
   * Object)} on one thread does not erase the record of another thread, which a retry may still
   * need. One record for each thread is enough, because the retry check only asks two things: did
   * another thread record a failure, and did this thread record one after the mark.
   */
  private final Map<Class<?>, Map<Object, Map<Long, RecordedFailure>>> m_classInvocationResults =
      new ConcurrentHashMap<>();

  /**
   * The test methods whose {@code @BeforeMethod} or {@code @AfterMethod} methods failed or were
   * skipped, with the CONTINUE policy or when the configuration method has ignoreFailure. Without
   * those, the record goes on the class instead. For each test method, the map holds a record for
   * each invocation token, and a shared record when a firstTimeOnly method failed.
   */
  protected final Map<ITestNGMethod, Map<Object, RecordedFailure>> m_methodInvocationResults =
      new ConcurrentHashMap<>();

  /**
   * Gives each recorded failure a number, in the order of recording. A caller can then ask only
   * about the failures recorded after a given point. See {@link #currentFailureMark()}.
   */
  private final AtomicLong m_failureSequence = new AtomicLong();

  private final boolean m_continueOnFailedConfiguration;
  private boolean m_hasTestTagLevelFailures = false;
  /**
   * The test classes whose {@code @BeforeClass} method failed, each with the instances that failed.
   * {@link #canIgnoreConfigFailure(IClass, ITestNGMethod, Object)} reads it to pick the
   * configuration methods that it checks. The key is the class under test, not the class that
   * declares the configuration method. So a failure in an interface default method, in a shared
   * superclass or in another {@code @Factory} instance does not change the check for another class
   * or instance.
   */
  private final Map<Class<?>, Set<Object>> m_classesWithClassLevelFailures =
      new ConcurrentHashMap<>();
  /**
   * The test classes whose {@code @BeforeMethod} method failed, each with the instances that
   * failed.
   */
  private final Map<Class<?>, Set<Object>> m_classesWithTestMethodLevelFailures =
      new ConcurrentHashMap<>();

  /**
   * The groups whose {@code @BeforeGroups} method failed or was skipped. Many threads use the
   * invoker at the same time, so the map must be safe for them.
   */
  private final Map<String, RecordedFailure> m_beforegroupsFailures = new ConcurrentHashMap<>();

  /**
   * The gates of the {@code @BeforeMethod(firstTimeOnly = true)} methods. The key is the
   * configuration method, the test method and the test instance. The worker that claims a gate runs
   * the configuration method. Each other worker waits until that run ends, with a pass or a
   * failure, before it goes on. The workers of a parallel data provider share one ITestNGMethod. A
   * plain set of claims would let them start the test while the firstTimeOnly method still runs.
   */
  private final ConcurrentHashMap<Object, FirstTimeOnlyGate> m_firstTimeOnlyGates =
      new ConcurrentHashMap<>();

  /**
   * A hook for tests. It runs after the invoker records a method-level configuration failure, and
   * before it looks up that record. It is null outside tests. A test sets it to change the shared
   * invocation count between those two steps. For a failure, user code cannot run at that point:
   * the listeners run before the record, and the lookup comes right after it. For a skip, the
   * configuration listeners run after the record and before the lookup.
   */
  static volatile @Nullable Consumer<ITestNGMethod> afterMethodFailureRecorded;

  private final IConfigurationListener internalConfigurationListener;

  /**
   * Creates a configuration invoker. It reads the configuration failure policy from the suite of
   * {@code testContext}.
   *
   * @param notifier the object that records the results of the {@code <test>}.
   * @param invokedMethodListeners the {@link IInvokedMethodListener} listeners to run around each
   *     configuration method.
   * @param testContext the context of the {@code <test>}.
   * @param suiteState the record of whether a {@code @BeforeSuite} or {@code @AfterSuite} method
   *     failed or was skipped.
   * @param configuration the configuration of the run.
   * @param internalConfigurationListener the listener of TestNG that keeps the configuration
   *     results of the {@code <test>}.
   * @param suiteRunner the suite runner. It gets a call before and after each invocation that runs
   *     the listeners.
   */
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
   * Returns whether a recorded configuration failure applies to this call. It sets no retry mark,
   * so no failure is left out because of a retry.
   *
   * @return {@code true} when a recorded failure or skip of a configuration method applies to this
   *     call.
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
      // A @BeforeSuite or @AfterSuite method failed or was skipped. That counts for each caller.
      return true;
    }

    boolean annotationFound = canIgnoreConfigFailure(testClass, configMethod, instance);
    boolean hasConfigurationFailures = classConfigurationFailed(cls, instance, ignoredFailureMark);
    if (hasConfigurationFailures) {
      if (annotationFound) {
        // A configuration method at the level of the failure has ignoreFailure = true.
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
    // For a class-level configuration method, such as @BeforeClass, testNGMethod is null.
    if ((m_continueOnFailedConfiguration || annotationFound) && hasConfigFailure(testNGMethod)) {
      // hasConfigFailure() is false for a null method. Arguments that carry a test method also
      // carry its instance. So both are set on this branch.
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

    // Check for a failed or skipped @BeforeGroups method of one of the groups.
    for (String group : groups) {
      if (isRecordedAfter(m_beforegroupsFailures.get(group), ignoredFailureMark)) {
        result = true;
        break;
      }
    }
    return result;
  }

  /**
   * Returns whether a record counts for the caller. A null is no record. A record counts unless the
   * thread of the caller made it before the mark of the caller. Such a record comes from the
   * attempt that the caller retries. A record that another thread made in the same time counts.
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
   * Returns whether one of {@code failures} counts for the caller, as {@link
   * #isRecordedAfter(RecordedFailure, long)} decides. A null or empty collection has no record.
   *
   * @return true if one of {@code failures} is a recorded failure that the caller did not ask to
   *     ignore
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
   * Returns whether {@code failures} holds a record for {@code key} that counts for the caller. The
   * map does not accept a null key, so a null key has no record.
   *
   * @return true if {@code failures} holds a record for {@code key} that the caller did not ask to
   *     ignore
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
   * Runs the {@code @BeforeGroups} methods that are due before the test method in {@code
   * arguments}. Then it marks the groups of the test method as done, so that their methods do not
   * run again.
   *
   * @param arguments the test method, its instance, its parameters and the group methods of the
   *     {@code <test>}.
   */
  @Override
  public void invokeBeforeGroupsConfigurations(GroupConfigMethodArguments arguments) {
    String[] groups = arguments.getTestMethod().getGroups();

    ITestNGMethod[] beforeMethodsArray =
        arguments
            .getGroupMethods()
            .getBeforeGroupMethodsForGroup(groups)
            .toArray(new ITestNGMethod[0]);

    // Run the groups methods that are due.
    if (beforeMethodsArray.length > 0) {
      ITestNGMethod[] filteredConfigurations =
          Arrays.stream(beforeMethodsArray)
              .filter(ConfigInvoker::isGroupLevelConfigurationMethod)
              .toArray(ITestNGMethod[]::new);
      if (filteredConfigurations.length != 0) {
        // Do not pass the test class. The groups method can be in another class, and the call below
        // keeps only the methods of the test class when it gets one.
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

    // Mark the groups as done. The workers that wait for them go on, and get no methods.
    arguments.getGroupMethods().removeBeforeGroups(groups);
  }

  private static boolean isGroupLevelConfigurationMethod(ITestNGMethod itm) {
    return itm.hasBeforeGroupsConfiguration() || itm.hasAfterGroupsConfiguration();
  }

  @Override
  public void invokeAfterGroupsConfigurations(GroupConfigMethodArguments arguments) {
    // Only a test method in a group can start @AfterGroups methods.
    if (arguments.getTestMethod().getGroups().length == 0) {
      return;
    }

    // Get the @AfterGroups methods that are due. Collect their groups, to remove them below.
    Set<String> filteredGroups = new HashSet<>();
    ITestNGMethod[] filteredConfigurations =
        arguments.getGroupMethods().getAfterGroupMethods(arguments.getTestMethod()).stream()
            .peek(t -> filteredGroups.addAll(Arrays.asList(t.getGroups())))
            .filter(ConfigInvoker::isGroupLevelConfigurationMethod)
            .toArray(ITestNGMethod[]::new);
    if (filteredConfigurations.length != 0) {
      // Do not pass the test class. The groups method can be in another class, and the call below
      // keeps only the methods of the test class when it gets one.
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

    // Remove the groups, so that their methods do not run again.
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
    // GITHUB-2448. The configuration methods of this call that failed, were skipped or are
    // disabled. A method that runs in spite of earlier failures still obeys its own
    // dependsOnMethods.
    Set<ITestNGMethod> notPassed = new HashSet<>();

    for (ITestNGMethod tm : methods) {
      if (null == arguments.getTestClass()) {
        arguments.setTestClass(Utils.requireTestClassOf(tm));
      }
      // Set just above when it was null.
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
        // The configuration method has its own instance, or the caller gives one.
        Class<?> objectClass = Objects.requireNonNull(inst).getClass();
        ConstructorOrMethod method = tm.getConstructorOrMethod();

        // Run the configuration method only when the @Test of the class of the instance does not
        // disable that class, or when the method has alwaysRun = true.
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
          // GITHUB-2448. A disabled configuration method did not pass. So a method that depends on
          // it must not run either.
          notPassed.add(tm);
          continue;
        }
        // GITHUB-1622. This check only reads fields, so it comes before the checks that search the
        // maps.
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
          // The listeners see the status SKIP in beforeConfiguration, and in beforeInvocation when
          // it runs.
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
          // Record the skip on what the method would have set up, so that the tests that need it
          // are skipped too. A skip is not a failure. So it does not change the level flags that
          // decide where a later class looks for ignoreFailure.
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
   * GITHUB-2448. Returns whether {@code tm} depends, through {@code dependsOnMethods}, on one of
   * the {@code notPassed} configuration methods of this call.
   */
  private static boolean dependsOnAnyOf(
      ITestNGMethod tm, ITestNGMethod[] methods, Set<ITestNGMethod> notPassed) {
    if (notPassed.isEmpty() || tm.getMethodsDependedUpon().length == 0) {
      return false;
    }
    return Arrays.stream(MethodHelper.findDependedUponMethods(tm, methods))
        .anyMatch(notPassed::contains);
  }

  /**
   * Runs one configuration method on {@code targetInstance}, and sets the status of {@code
   * testResult}. The invoked-method listeners run before and after it. When a listener marks the
   * result as skipped, the method does not run. In a dry run, the method does not run and the
   * status is SUCCESS. When the method fails, the status is FAILURE and the exception goes to the
   * caller.
   */
  // TODO: Make this method more like invokeMethod(), so that it handles the calls to
  // IInvokedMethodListener better.
  private void invokeConfigurationMethod(
      Object targetInstance, ITestNGMethod tm, Object[] params, ITestResult testResult)
      throws InvocationTargetException, IllegalAccessException {
    // Record the current thread on the method.
    tm.setId(ThreadUtil.currentThreadInfo());

    InvokedMethod invokedMethod = new InvokedMethod(System.currentTimeMillis(), testResult);

    runInvokedMethodListeners(BEFORE_INVOCATION, invokedMethod, testResult);

    if (tm instanceof IInvocationStatus) {
      ((IInvocationStatus) tm).setInvokedAt(invokedMethod.getDate());
    }
    if (testResult.getStatus() == ITestResult.SKIP) {
      // A listener marked the result as skipped.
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

  /**
   * Records what the skipped configuration method leaves behind, marks {@code testResult} as
   * skipped, and runs the configuration listeners for the end of the method.
   */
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

    // The annotation tells which kind of configuration method failed. Record the failure for
    // that kind.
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
   * Claims the gate of a firstTimeOnly configuration method for this worker, or waits until the
   * worker that claimed it is done. The gate is for one test method and one test instance.
   *
   * @return the gate that this worker must complete after it runs the method, or {@code null} when
   *     this worker must not run it. It also returns {@code null} when {@code config} is not a
   *     firstTimeOnly method, so call it only for a firstTimeOnly method.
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

  /**
   * A gate that lets one worker run a firstTimeOnly configuration method for one test method and
   * test instance. The other workers wait until that run is done. The gate cannot be used again.
   */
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

  /**
   * Returns whether a class-level failure record counts for the caller. For {@code cls} itself, a
   * record for any instance counts. For a superclass or an interface of {@code cls}, only a record
   * for {@code instance}, or for no instance, counts.
   *
   * @return true if a configuration failure of {@code cls} or of one of its supertypes counts
   */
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
    // Both come from one set of arguments. Arguments that carry a test method also carry its
    // instance. So the instance is not null here.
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
   * Records a configuration method that failed or was skipped. The record goes on the scope of the
   * method: the suite, the classes of a {@code <test>}, a class, a test method, or the groups of a
   * before-groups method. The methods in that scope can then be skipped. A failed or skipped
   * after-groups method leaves no record.
   *
   * @param failed true if the method failed, or skipped itself with a {@link
   *     org.testng.SkipException}. False if it was skipped because of an earlier failure. Only a
   *     failure changes the level flags that {@link #canIgnoreConfigFailure(IClass, ITestNGMethod,
   *     Object)} reads. A skip in one class must not change where a later class looks for {@code
   *     ignoreFailure}.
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
    // For @BeforeClass or @AfterClass, record the class of the configuration method. With the
    // CONTINUE policy, or with ignoreFailure, record the class under test instead.
    if (annotation.getBeforeTestClass() || annotation.getAfterTestClass()) {
      // currentTestMethod is null for a @BeforeClass method, so the class under test comes from
      // testClass.
      Class<?> clazzToUse = tm.getRealClass();
      if (m_continueOnFailedConfiguration || annotation.isIgnoreFailure()) {
        clazzToUse = testClass.getRealClass();
      }
      setClassInvocationFailure(clazzToUse, instance);
      if (failed && annotation.getBeforeTestClass()) {
        markLevelFailure(m_classesWithClassLevelFailures, testClass.getRealClass(), instance);
      }
    }

    // For @BeforeMethod or @AfterMethod, record the test method with the CONTINUE policy, or when
    // the configuration method has ignoreFailure. Otherwise record the class of the configuration
    // method.
    else if (annotation.getBeforeTestMethod() || annotation.getAfterTestMethod()) {
      if (m_continueOnFailedConfiguration || canIgnoreConfigFailure(tm)) {
        setMethodInvocationFailure(currentTestMethod, instance, parameterIndex, invocationCount);
        // Record a shared failure only for a firstTimeOnly method that failed. A skip after a
        // failure of one row is not a shared failure. A record here would skip the other rows
        // under CONTINUE.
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

    // For @BeforeSuite or @AfterSuite, mark the suite as failed. Each later check then reports a
    // failure.
    else if (annotation.getBeforeSuite() || annotation.getAfterSuite()) {
      m_suiteState.failed();
    }

    // For @BeforeTest or @AfterTest, record the class of the configuration method. Also record
    // each class of each <test> of the suite that lists that class.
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
    // Walk up from the class under test towards Object, and stop at the first class with a
    // record. The test method can be in a subclass, while the failed configuration method is in a
    // superclass.
    while (!cls.equals(Object.class)) {
      set = m_classInvocationResults.get(cls);
      if (set != null) {
        break;
      }
      cls = cls.getSuperclass();
    }
    if (set == null) {
      // The caller saw a record for this class or a supertype, and records are not removed. So
      // reaching this point means a bug in TestNG.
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
    if (configMethod == null) { // A test method asks.
      // Pick the level of the failure, from the narrowest: @BeforeMethod, then @BeforeClass, then
      // @BeforeTest.
      if (hasTestMethodLevelFailures) {
        methods = tc.getBeforeTestMethods();
      } else if (hasClassLevelFailures) {
        // No @BeforeMethod failure: check the @BeforeClass methods.
        methods = tc.getBeforeClassMethods();
      } else if (m_hasTestTagLevelFailures) {
        // No @BeforeClass failure either: check the @BeforeTest methods.
        methods = tc.getBeforeTestConfigurationMethods();
      }
    } else { // A configuration method asks.
      // Pick the level of the failure, from the widest: @BeforeTest, then @BeforeClass, then
      // @BeforeMethod.
      if (m_hasTestTagLevelFailures) {
        methods = tc.getBeforeTestConfigurationMethods();
      } else if (hasClassLevelFailures) {
        // No @BeforeTest failure: check the @BeforeClass methods.
        methods = tc.getBeforeClassMethods();
      } else if (hasTestMethodLevelFailures) {
        // No @BeforeClass failure either: check the @BeforeMethod methods.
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
