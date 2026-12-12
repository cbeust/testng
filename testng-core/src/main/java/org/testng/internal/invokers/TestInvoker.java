package org.testng.internal.invokers;

import static org.testng.internal.invokers.InvokedMethodListenerMethod.AFTER_INVOCATION;
import static org.testng.internal.invokers.InvokedMethodListenerMethod.BEFORE_INVOCATION;
import static org.testng.internal.invokers.Invoker.CAN_RUN_FROM_CLASS;
import static org.testng.internal.invokers.ParameterHandler.ParameterBag;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.testng.DataProviderHolder;
import org.testng.EmptyDataProviderBehavior;
import org.testng.IClassListener;
import org.testng.IDataProviderListener;
import org.testng.IDataProviderMethod;
import org.testng.IHookable;
import org.testng.IInvokedMethod;
import org.testng.IInvokedMethodListener;
import org.testng.IParameterResolver;
import org.testng.IRetryAnalyzer;
import org.testng.ISuite;
import org.testng.ISuiteRunnerListener;
import org.testng.ITestClass;
import org.testng.ITestContext;
import org.testng.ITestListener;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.Reporter;
import org.testng.SkipException;
import org.testng.SuiteRunState;
import org.testng.SuiteRunner;
import org.testng.TestException;
import org.testng.TestNGException;
import org.testng.TestNotInvokedException;
import org.testng.TestRunner;
import org.testng.collections.CollectionUtils;
import org.testng.internal.AutoCloseableLock;
import org.testng.internal.BaseTestMethod;
import org.testng.internal.ConfigurationGroupMethods;
import org.testng.internal.ConstructorOrMethod;
import org.testng.internal.IConfiguration;
import org.testng.internal.IObject;
import org.testng.internal.IParameterInfo;
import org.testng.internal.ITestResultNotifier;
import org.testng.internal.ListenerOrderDeterminer;
import org.testng.internal.MethodGroupsHelper;
import org.testng.internal.MethodHelper;
import org.testng.internal.MethodInstance;
import org.testng.internal.ParameterResolverHolder;
import org.testng.internal.Parameters;
import org.testng.internal.RegexpExpectedExceptionsHolder;
import org.testng.internal.RuntimeBehavior;
import org.testng.internal.TestListenerHelper;
import org.testng.internal.TestResult;
import org.testng.internal.Utils;
import org.testng.internal.invokers.InvokeMethodRunnable.TestNGRuntimeException;
import org.testng.internal.thread.ThreadExecutionException;
import org.testng.internal.thread.ThreadUtil;
import org.testng.thread.IWorker;
import org.testng.xml.XmlSuite;

class TestInvoker extends BaseInvoker implements ITestInvoker {

  private final ConfigInvoker invoker;
  private final DataProviderHolder holder;
  private final ParameterResolverHolder parameterResolverHolder;
  private final List<IClassListener> m_classListeners;
  private final boolean m_skipFailedInvocationCounts;

  /**
   * The failures shared by the invocations of a method with a threadPoolSize, by the clone each
   * invocation runs as. The clones of a method are equal to one another, hence the identity.
   */
  private final Map<ITestNGMethod, PooledFailures> m_pooledFailures =
      Collections.synchronizedMap(new IdentityHashMap<>());

  public TestInvoker(
      ITestResultNotifier m_notifier,
      ITestContext m_testContext,
      SuiteRunState m_suiteState,
      IConfiguration m_configuration,
      Collection<IInvokedMethodListener> m_invokedMethodListeners,
      DataProviderHolder holder,
      ParameterResolverHolder parameterResolverHolder,
      List<IClassListener> m_classListeners,
      boolean m_skipFailedInvocationCounts,
      ConfigInvoker invoker,
      ISuiteRunnerListener suiteRunner) {
    super(
        m_notifier,
        m_invokedMethodListeners,
        m_testContext,
        m_suiteState,
        m_configuration,
        suiteRunner);
    this.holder = holder;
    this.parameterResolverHolder = parameterResolverHolder;
    this.m_classListeners = m_classListeners;
    this.m_skipFailedInvocationCounts = m_skipFailedInvocationCounts;
    this.invoker = invoker;
  }

  @Override
  public ITestResultNotifier getNotifier() {
    return m_notifier;
  }

  @Override
  public List<ITestResult> invokeTestMethods(
      ITestNGMethod testMethod,
      ConfigurationGroupMethods groupMethods,
      @Nullable Object instance,
      ITestContext context) {
    // Potential bug here if the test method was declared on a parent class
    if (testMethod.getTestClass() == null) {
      throw new IllegalArgumentException(
          "COULDN'T FIND TESTCLASS FOR " + testMethod.getRealClass());
    }

    if (!MethodHelper.isEnabled(
        testMethod.getConstructorOrMethod().requireMethod(), annotationFinder())) {
      // return if the method is not enabled. No need to do any more calculations
      return Collections.emptyList();
    }

    Map<String, String> parameters = testMethod.findMethodParameters(context.getCurrentXmlTest());
    // By the time this testMethod to be invoked,
    // all dependencies should be already run or we need to skip this method,
    // so invocation count should not affect dependencies check
    String okToProceed = checkDependencies(testMethod);

    if (okToProceed != null) {
      //
      // Not okToProceed. Test is being skipped
      //
      List<ITestResult> results = new ArrayList<>();
      Consumer<ITestResult> resultProcessor =
          result -> {
            m_notifier.addSkippedTest(testMethod, result);
            InvokedMethod invokedMethod = new InvokedMethod(System.currentTimeMillis(), result);
            invokeListenersForSkippedTestResult(result, invokedMethod);
          };
      boolean reportAllDataDrivenTestsAsSkipped =
          m_configuration.getReportAllDataDrivenTestsAsSkipped();
      if (reportAllDataDrivenTestsAsSkipped && testMethod.isDataDriven()) {
        ParameterHandler handler =
            new ParameterHandler(
                m_configuration.getObjectFactory(),
                annotationFinder(),
                buildDataProviderHolder(),
                getParameterResolvers(),
                1);

        ParameterBag bag =
            handler.createParameters(
                testMethod, new HashMap<>(), new HashMap<>(), context, instance);
        if (bag.parameterHolder != null) {
          ParameterHolder parameterHolder = bag.parameterHolder;
          // Read once: the accessor sorts the resolvers, and every row would otherwise re-sort
          // them.
          Collection<IParameterResolver> resolvers = getParameterResolvers();
          try {
            // The loop runs inside the try, so the holder is released when the iterator throws.
            boolean reportedRow = false;
            for (Object @Nullable [] next :
                CollectionUtils.asIterable(parameterHolder.parameters)) {
              if (next == null) {
                // The indices leave out this row.
                continue;
              }
              // Reported, never invoked: the owned positions are shaped, not resolved. A
              // resolver that opens something would otherwise open one per row that nothing
              // closes, and one that throws would take the whole report down.
              Object[] parameterValues =
                  Parameters.parametersForReporting(next, testMethod, context, resolvers);
              ITestResult result =
                  registerSkippedTestResult(
                      testMethod,
                      System.currentTimeMillis(),
                      new Throwable(okToProceed),
                      parameterValues);
              resultProcessor.accept(result);
              results.add(result);
              reportedRow = true;
            }
            // No row to report: the data provider returned none, or the indices leave out each
            // row that it returned. Both get the one skipped result of an empty data provider.
            if (!reportedRow
                && m_configuration.getEmptyDataProviderBehavior()
                    == EmptyDataProviderBehavior.SKIP) {
              ITestResult result =
                  registerSkippedTestResult(
                      testMethod, System.currentTimeMillis(), new Throwable(okToProceed));
              resultProcessor.accept(result);
              results.add(result);
            }
          } finally {
            parameterHolder.close();
          }
        } else {
          ITestResult result =
              registerSkippedTestResult(
                  testMethod, System.currentTimeMillis(), new Throwable(okToProceed));
          resultProcessor.accept(result);
          results.add(result);
        }
      } else {
        ITestResult result =
            registerSkippedTestResult(
                testMethod, System.currentTimeMillis(), new Throwable(okToProceed));
        resultProcessor.accept(result);
        results.add(result);
      }
      testMethod.incrementCurrentInvocationCount();
      GroupConfigMethodArguments args =
          new GroupConfigMethodArguments.Builder()
              .forTestMethod(testMethod)
              .withGroupConfigMethods(groupMethods)
              .forInstance(instance)
              .withParameters(parameters)
              .build();
      this.invoker.invokeAfterGroupsConfigurations(args);
      return Collections.unmodifiableList(results);
    }

    // For invocationCount > 1 and threadPoolSize > 1 run this method in its own pool thread.
    if (testMethod.getInvocationCount() > 1 && testMethod.getThreadPoolSize() > 1) {
      return invokePooledTestMethods(testMethod, parameters, groupMethods, context);
    }

    long timeOutInvocationCount = testMethod.getInvocationTimeOut();
    // FIXME: Is this correct?
    boolean onlyOne = testMethod.getThreadPoolSize() > 1 || timeOutInvocationCount > 0;

    ITestClass testClass = testMethod.getTestClass();
    UUID instanceId = TestNgMethodUtils.configInstanceId(testMethod);
    ITestNGMethod[] beforeMethods =
        TestNgMethodUtils.filterBeforeTestMethods(
            instance, testClass, CAN_RUN_FROM_CLASS, instanceId);
    ITestNGMethod[] afterMethods =
        TestNgMethodUtils.filterAfterTestMethods(
            instance, testClass, CAN_RUN_FROM_CLASS, instanceId);
    int invocationCount = onlyOne ? 1 : testMethod.getInvocationCount();

    TestMethodArguments arguments =
        new TestMethodArguments.Builder()
            .usingInstance(instance)
            .forTestMethod(testMethod)
            .withParameters(parameters)
            .forTestClass(testClass)
            .usingBeforeMethods(beforeMethods)
            .usingAfterMethods(afterMethods)
            .usingGroupMethods(groupMethods)
            .build();
    MethodInvocationAgent agent = new MethodInvocationAgent(arguments, this, context);
    while (invocationCount-- > 0) {
      invocationCount = agent.invoke(invocationCount);
    }

    List<ITestResult> results = agent.getResult();
    if (results.isEmpty()
        && TestNgMethodUtils.sawEmptyDataProvider(testMethod)
        // A pooled invocation reports through invokePooledTestMethods, once for the whole pool.
        && !TestNgMethodUtils.isPooledInvocationClone(testMethod)
        && m_configuration.getEmptyDataProviderBehavior() == EmptyDataProviderBehavior.SKIP) {
      return Collections.singletonList(
          reportEmptyDataProvider(testMethod, context, System.currentTimeMillis()));
    }
    return results;
  }

  /**
   * invokeTestMethods() eventually converge here to invoke a single @Test method.
   *
   * <p>This method is responsible for actually invoking the method. It decides if the invocation
   * must be done:
   *
   * <ul>
   *   <li>through an <code>IHookable</code>
   *   <li>directly (through reflection)
   *   <li>in a separate thread (in case it needs to timeout)
   * </ul>
   *
   * <p>This method is also responsible for
   * invoking @BeforeGroup, @BeforeMethod, @AfterMethod, @AfterGroup if it is the case for the
   * passed in @Test method.
   */
  @Override
  public ITestResult invokeTestMethod(
      TestMethodArguments arguments, XmlSuite suite, FailureContext failureContext) {
    // Mark this method with the current thread id
    arguments.getTestMethod().setId(ThreadUtil.currentThreadInfo());

    return invokeMethod(arguments, suite, failureContext);
  }

  @Override
  public FailureContext retryFailed(
      TestMethodArguments arguments,
      List<ITestResult> result,
      int failureCount,
      ITestContext testContext) {
    FailureContext failure = new FailureContext();
    failure.count.set(failureCount);
    // Read once: the accessor sorts the resolvers, and every attempt would otherwise re-sort them.
    Collection<IParameterResolver> resolvers = getParameterResolvers();
    // The result of a retry that invoked nothing, because its row could not be built again.
    @Nullable ITestResult uninvoked = null;
    do {
      failure.instances = new ArrayList<>();
      boolean cacheData =
          Optional.ofNullable(arguments.getTestMethod().getDataProviderMethod())
              .map(IDataProviderMethod::cacheDataForTestRetries)
              .orElse(true);
      Object[] parameterValues = arguments.getParameterValues();
      // Whether this attempt's arguments already went through the matcher -- and so through the
      // resolvers -- on the way here. Every other route reuses a built array, and has to resolve
      // the owned positions again: a retry is an invocation of its own.
      boolean rebuilt = false;
      // Set when this attempt already has its result -- a row that could not be rebuilt -- and
      // there is nothing left to invoke.
      boolean reported = false;
      if (!cacheData) {
        Map<String, String> allParameters = new HashMap<>();
        int verbose = testContext.getCurrentXmlTest().getVerbose();
        ParameterHandler handler =
            new ParameterHandler(
                m_configuration.getObjectFactory(),
                annotationFinder(),
                this.holder,
                resolvers,
                verbose);

        ParameterBag bag =
            handler.createParameters(
                arguments.getTestMethod(), arguments.getParameters(), allParameters, testContext);
        if (bag.hasErrors()) {
          // The row could not be rebuilt -- a provider that answers only once, say. That is the
          // outcome of this retry, and it is reported the way the first attempt would have been.
          // Leaving the loop with nothing recorded turned a failed method into a skipped one.
          ITestResult tr = classifyParameterFailure(bag);
          reportUninvoked(arguments.getTestMethod(), tr);
          result.add(tr);
          reported = true;
          uninvoked = tr;
        }
        if (!reported && bag.parameterHolder != null) {
          try {
            Iterator<Object @Nullable []> it = bag.parameterHolder.parameters;
            int targetIndex = arguments.getParametersIndex();
            for (int i = 0; it.hasNext(); i++) {
              Object @Nullable [] current = it.next();
              if (i == targetIndex) {
                // An interceptor that drops or reorders rows can move the target onto an
                // excluded position; fall back to the values the retry came in with rather
                // than fail it.
                if (current != null) {
                  // A row straight from the data provider accounts only for the parameters the
                  // provider supplies. It has to go back through the matcher, or everything
                  // TestNG supplies itself -- a native injection, a resolved parameter -- is
                  // dropped and the retry invokes the method with the wrong arity.
                  try {
                    parameterValues =
                        Parameters.injectParameters(
                            current, arguments.getTestMethod(), testContext, resolvers);
                  } catch (TestNGException rowDoesNotFit) {
                    // The re-read row no longer fits the method. That fails this retry, carrying
                    // the row it was given, and leaves the other rows to run.
                    ITestResult tr =
                        resultForRowThatDoesNotFit(
                            arguments.getTestMethod(), current, rowDoesNotFit);
                    reportUninvoked(arguments.getTestMethod(), tr);
                    result.add(tr);
                    reported = true;
                    uninvoked = tr;
                  }
                  rebuilt = true;
                }
                break;
              }
            }
          } finally {
            bag.parameterHolder.close();
          }
        }
      }
      if (reported) {
        break;
      }
      if (!rebuilt && parameterValues != null) {
        // The row is reused, the resolution is not. Only the positions a resolver owns change.
        try {
          parameterValues =
              Parameters.resolveAgain(
                  parameterValues, arguments.getTestMethod(), testContext, resolvers);
        } catch (TestNGException resolverFailed) {
          // A resolver that breaks on the retry fails this retry, carrying the arguments the
          // attempt came in with, and leaves the other rows to run.
          ITestResult tr =
              resultForRowThatDoesNotFit(
                  arguments.getTestMethod(), parameterValues, resolverFailed);
          reportUninvoked(arguments.getTestMethod(), tr);
          result.add(tr);
          uninvoked = tr;
          break;
        }
      }
      TestMethodArguments tma =
          new TestMethodArguments.Builder()
              .usingArguments(arguments)
              .withParameterValues(parameterValues)
              .withParameters(arguments.getParameters())
              .build();

      // What the attempt being retried recorded -- its own teardown failure, typically -- does
      // not hold this attempt back. A failure recorded from here on does, and the mark is taken
      // per attempt so that a failure during one retry holds back the next one.
      failure.ignoredFailureMark = invoker.currentFailureMark();
      result.add(invokeMethod(tma, testContext.getSuite().getXmlSuite(), failure));
    } while (!failure.instances.isEmpty());
    if (uninvoked != null && !arguments.getTestMethod().hasMoreInvocation()) {
      // The attempt before this retry left its lastTimeOnly teardown to the retry, which invoked
      // nothing. Without this, the teardown would not run at all.
      ITestNGMethod[] lastTimeOnly =
          TestNgMethodUtils.filterLastTimeOnlyTeardownMethods(
              arguments.getTestMethod(), arguments.getAfterMethods());
      if (lastTimeOnly.length > 0) {
        runConfigMethods(
            arguments,
            testContext.getSuite().getXmlSuite(),
            uninvoked,
            lastTimeOnly,
            failure.ignoredFailureMark,
            arguments.getTestMethod().getCurrentInvocationCount());
      }
    }
    // The caller keeps this context for the invocations that follow, and those are not retries.
    failure.ignoredFailureMark = IConfigInvoker.NO_IGNORED_FAILURES;
    return failure;
  }

  /**
   * A result for a retry whose re-read row no longer fits the method: a failure carrying the row it
   * was given, so the failure is attributed to that row and the rows after it still run.
   */
  private ITestResult resultForRowThatDoesNotFit(
      ITestNGMethod testMethod, Object[] row, TestNGException cause) {
    ITestResult tr = TestResult.newTestResultWithCauseAs(testMethod, m_testContext, cause);
    tr.setParameters(row);
    tr.setStatus(ITestResult.FAILURE);
    return tr;
  }

  /**
   * Gives the error result a parameter bag carries its status. A data provider failure is a skip
   * unless the configuration, or the provider, asks for it to fail the test; a TestNG diagnostic is
   * always a failure.
   */
  private ITestResult classifyParameterFailure(ParameterBag bag) {
    ITestResult tr = Objects.requireNonNull(bag.errorResult, "a bag with errors carries them");
    Throwable throwable = tr.getThrowable();
    boolean bubbleUpFailures =
        m_configuration.isPropagateDataProviderFailureAsTestFailure() || bag.isBubbleUpFailures();
    boolean failure =
        !(throwable instanceof SkipException)
            && (throwable instanceof TestNGException || bubbleUpFailures);
    tr.setStatus(failure ? ITestResult.FAILURE : ITestResult.SKIP);
    return tr;
  }

  @Override
  public ITestResult failRowThatDoesNotFit(
      ITestNGMethod testMethod, Object[] row, TestNGException cause) {
    ITestResult tr = resultForRowThatDoesNotFit(testMethod, row, cause);
    reportUninvoked(testMethod, tr);
    return tr;
  }

  /** Reports a result standing for an invocation that did not run, by the status it was given. */
  private void reportUninvoked(ITestNGMethod testMethod, ITestResult tr) {
    if (tr.getStatus() == ITestResult.FAILURE) {
      m_notifier.addFailedTest(testMethod, tr);
    } else {
      m_notifier.addSkippedTest(testMethod, tr);
    }
    runTestResultListener(tr);
  }

  @Override
  public void runTestResultListener(ITestResult tr) {
    // For onTestStart method, still run as insert order
    // but regarding
    // onTestSkipped/onTestFailedButWithinSuccessPercentage/onTestFailedWithTimeout/onTestFailure/onTestSuccess, it should be reverse order.
    boolean isFinished = tr.getStatus() != ITestResult.STARTED;
    List<ITestListener> listeners =
        isFinished
            ? ListenerOrderDeterminer.reversedOrder(
                m_notifier.getTestListeners(), m_configuration.getListenerComparator())
            : ListenerOrderDeterminer.order(
                m_notifier.getTestListeners(), m_configuration.getListenerComparator());
    List<ITestListener> exitCode = Collections.singletonList(m_notifier.getExitCodeListener());
    if (m_testContext instanceof TestRunner) {
      ((TestRunner) m_testContext).notifyTestListenersIfNotFrozen(tr, listeners, exitCode);
      return;
    }
    TestListenerHelper.runTestListeners(tr, listeners);
    TestListenerHelper.runTestListeners(tr, exitCode);
  }

  private Collection<IDataProviderListener> dataProviderListeners() {
    ISuite suite = this.m_testContext.getSuite();
    Collection<IDataProviderListener> dpListeners = new HashSet<>(this.holder.getListeners());
    if (suite instanceof SuiteRunner) {
      Collection<IDataProviderListener> listeners =
          ((SuiteRunner) suite).getDataProviderListeners();
      dpListeners.addAll(listeners);
    }
    return dpListeners;
  }

  @Override
  public Collection<IParameterResolver> getParameterResolvers() {
    return this.parameterResolverHolder.getResolvers();
  }

  private DataProviderHolder buildDataProviderHolder() {
    DataProviderHolder holder = new DataProviderHolder(m_configuration);
    holder.addListeners(dataProviderListeners());
    holder.addInterceptors(this.holder.getInterceptors());
    return holder;
  }

  /**
   * Checks to see of the test method has certain dependencies that prevents TestNG from executing
   * it
   *
   * @param testMethod test method being checked for
   * @return error message or null if dependencies have been run successfully
   */
  private @Nullable String checkDependencies(ITestNGMethod testMethod) {
    // If this method is marked alwaysRun, no need to check for its dependencies
    if (testMethod.isAlwaysRun()) {
      return null;
    }

    // Any missing group?
    if (testMethod.getMissingGroup() != null && !testMethod.ignoreMissingDependencies()) {
      return "Method "
          + testMethod
          + " depends on nonexistent group \""
          + testMethod.getMissingGroup()
          + "\"";
    }

    // If this method depends on groups, collect all the methods that
    // belong to these groups and make sure they have been run successfully
    String[] groups = testMethod.getGroupsDependedUpon();
    ITestNGMethod[] allTestMethods = m_testContext.getAllTestMethods();
    if (null != groups && groups.length > 0) {
      // Get all the methods that belong to the group depended upon
      for (String element : groups) {
        ITestNGMethod[] methods =
            MethodGroupsHelper.findMethodsThatBelongToGroup(testMethod, allTestMethods, element);
        if (methods.length == 0 && !testMethod.ignoreMissingDependencies()) {
          // Group is missing
          return "Method " + testMethod + " depends on nonexistent group \"" + element + "\"";
        }
        if (failuresPresentInUpstreamDependency(testMethod, methods)) {
          return "Method "
              + testMethod
              + " depends on not successfully finished methods in group \""
              + element
              + "\"";
        }
      }
    } // depends on groups

    // If this method depends on other methods, make sure all these other
    // methods have been run successfully
    if (TestNgMethodUtils.cannotRunMethodIndependently(testMethod)) {
      ITestNGMethod[] methods = MethodHelper.findDependedUponMethods(testMethod, allTestMethods);

      if (failuresPresentInUpstreamDependency(testMethod, methods)) {
        String methodsInfo =
            Arrays.stream(methods)
                .map(tm -> tm.getQualifiedName() + "() on instance " + lazySafeInstanceLabel(tm))
                .collect(Collectors.joining("\n"));
        return String.format(
            "Method %s() on instance %s depends on not successfully finished methods \n[%s]",
            testMethod.getQualifiedName(), lazySafeInstanceLabel(testMethod), methodsInfo);
      }
    }

    return null;
  }

  /**
   * Builds a label identifying the instance a method is bound to, without forcing a lazy
   * {@code @Factory} instance to be created. For already-instantiated (eager) instances this keeps
   * the previous {@code instance.toString()} behavior.
   */
  private static String lazySafeInstanceLabel(ITestNGMethod method) {
    if (method instanceof BaseTestMethod && !((BaseTestMethod) method).isInstanceInstantiated()) {
      return method.getRealClass().getName() + "@<uninstantiated lazy factory instance>";
    }
    return String.valueOf(method.getInstance());
  }

  /**
   * To reduce thread contention and also to correctly handle thread-confinement this method invokes
   * the @BeforeGroups and @AfterGroups corresponding to the current @Test method.
   */
  private List<ITestResult> runWorkers(
      ITestNGMethod testMethod,
      List<IWorker<ITestNGMethod>> workers,
      int threadPoolSize,
      ConfigurationGroupMethods groupMethods,
      Map<String, String> parameters) {
    // Invoke @BeforeGroups on the original method (reduce thread contention,
    // and also solve thread confinement)
    ITestClass testClass = testMethod.getTestClass();
    // Only instantiate the instances when there are actually @BeforeGroups/@AfterGroups methods to
    // run; otherwise a lazy @Factory instance would be created here even though nothing needs it.
    boolean hasGroupConfigs =
        !groupMethods.getBeforeGroupsMethods().isEmpty()
            || !groupMethods.getAfterGroupsMethods().isEmpty();
    IObject.IdentifiableObject[] instances = IObject.objects(testClass, hasGroupConfigs);
    if (hasGroupConfigs) {
      for (IObject.IdentifiableObject instance : instances) {
        GroupConfigMethodArguments arguments =
            new GroupConfigMethodArguments.Builder()
                .forTestMethod(testMethod)
                .withGroupConfigMethods(groupMethods)
                .withParameters(parameters)
                .forInstance(instance.getInstance())
                .build();
        invoker.invokeBeforeGroupsConfigurations(arguments);
      }
    }

    long maxTimeOut =
        workers.parallelStream().map(IWorker::getTimeOut).max(Long::compare).orElse(-1L);

    ThreadUtil.execute(m_configuration, "methods", workers, threadPoolSize, maxTimeOut);

    //
    // Collect all the TestResults
    //
    List<ITestResult> result =
        workers
            .parallelStream()
            .filter(tmw -> tmw instanceof TestMethodWorker)
            .flatMap(tmw -> ((TestMethodWorker) tmw).getTestResults().stream())
            .collect(Collectors.toList());

    if (hasGroupConfigs) {
      for (IObject.IdentifiableObject instance : instances) {
        GroupConfigMethodArguments arguments =
            new GroupConfigMethodArguments.Builder()
                .forTestMethod(testMethod)
                .withGroupConfigMethods(groupMethods)
                .withParameters(parameters)
                .forInstance(instance.getInstance())
                .build();
        invoker.invokeAfterGroupsConfigurations(arguments);
      }
    }

    return result;
  }

  private boolean failuresPresentInUpstreamDependency(
      ITestNGMethod testMethod, ITestNGMethod[] methods) {
    // Make sure the method has been run successfully
    for (ITestNGMethod method : methods) {
      boolean onAnotherInstance = isOnlyOnAnotherInstance(testMethod, method, methods);
      Set<ITestResult> passedTests = m_notifier.getPassedTests(method);
      Set<ITestResult> results =
          onAnotherInstance ? passedTests : keepSameInstances(testMethod, passedTests);
      Set<ITestResult> failedTests = m_notifier.getFailedTests(method);
      Set<ITestResult> skippedAttempts = m_notifier.getSkippedTests(method);
      Set<ITestResult> failedResults =
          onAnotherInstance ? failedTests : keepSameInstances(testMethod, failedTests);
      Set<ITestResult> skippedResults =
          onAnotherInstance ? skippedAttempts : keepSameInstances(testMethod, skippedAttempts);
      // A retried attempt is recorded as skipped, so a passed result next to a skipped one can be a
      // retry that recovered. A failure is never a retried attempt: with data-provider rows, a row
      // that failed for good must not hide behind a row that passed and a retried attempt.
      boolean wasMethodRetried = !results.isEmpty() && !skippedAttempts.isEmpty();

      if (!failedResults.isEmpty() || (!wasMethodRetried && !skippedResults.isEmpty())) {
        // If failed results were returned on the same instance, then these tests didn't pass
        return true;
      }

      Optional<ITestResult> found =
          results.parallelStream().filter(testResult -> !testResult.isSuccess()).findAny();
      if (found.isPresent()) {
        return true;
      }
    }
    return false;
  }

  /**
   * GITHUB-2840. A {@code dependsOnMethods} name can only be found on another instance when the
   * instance of the test method has no copy of that method, for example when it names a method of
   * another class. The results of such a method count whatever instance they come from. When the
   * instance has a copy of the method, that copy is the dependency, and the copies on other
   * instances are left out, as before. The method is compared, not its name: a test method can
   * depend on a method of another class and on one of its own class that has the same name.
   *
   * @return true when the upstream method is a method dependency of the test method that its own
   *     instance cannot satisfy.
   */
  // Identity on purpose, for the reason given on keepSameInstances.
  @SuppressWarnings("ReferenceEquality")
  private static boolean isOnlyOnAnotherInstance(
      ITestNGMethod testMethod, ITestNGMethod upstream, ITestNGMethod[] methods) {
    if (testMethod.getGroupsDependedUpon().length != 0) {
      return false;
    }
    Object instance = testMethod.getInstance();
    if (instance == null || isBoundTo(upstream, instance)) {
      return false;
    }
    ConstructorOrMethod method = upstream.getConstructorOrMethod();
    return Arrays.stream(methods)
        .noneMatch(m -> isBoundTo(m, instance) && method.equals(m.getConstructorOrMethod()));
  }

  /**
   * @return true when the method is bound to the given instance. A lazy {@code @Factory} instance
   *     that has not been created yet cannot be that instance, and asking for it would create it
   *     before its tests are due to run.
   */
  @SuppressWarnings("ReferenceEquality")
  private static boolean isBoundTo(ITestNGMethod method, Object instance) {
    if (method instanceof BaseTestMethod && !((BaseTestMethod) method).isInstanceInstantiated()) {
      return false;
    }
    return method.getInstance() == instance;
  }

  /** @return the test results that apply to one of the instances of the testMethod. */
  // Identity on purpose: the instances compared are the test class objects a @Factory produced, and
  // TestNG does not own their equals. Two instances a user declared equal are still two instances
  // to the scheduler, and folding them together here would attribute one instance's results to
  // another.
  @SuppressWarnings("ReferenceEquality")
  private Set<ITestResult> keepSameInstances(ITestNGMethod method, Set<ITestResult> results) {
    Class<?> methodRealClass = Utils.requireTestClassOf(method).getRealClass();
    return results
        .parallelStream()
        .filter(
            r -> {
              Object resultInstance = r.getInstance();
              Object instance =
                  resultInstance != null ? resultInstance : r.getMethod().getInstance();
              if (method.getGroupsDependedUpon().length == 0) {
                // Consider equality of objects alone if we are NOT dealing with group dependency.
                return instance == method.getInstance();
              }
              // Keep this instance if
              // 1) It's on a different class or
              // 2) It's on the same class and on the same instance
              boolean unEqualTestClasses = !r.getTestClass().getRealClass().equals(methodRealClass);
              boolean sameInstance = instance == method.getInstance();
              return sameInstance || unEqualTestClasses;
            })
        .collect(Collectors.toSet());
  }

  /** Invokes a method that has a specified threadPoolSize. */
  private List<ITestResult> invokePooledTestMethods(
      ITestNGMethod testMethod,
      Map<String, String> parameters,
      ConfigurationGroupMethods groupMethods,
      ITestContext testContext) {
    //
    // Create the workers
    //
    List<IWorker<ITestNGMethod>> workers = new ArrayList<>();

    List<ITestNGMethod> clones = new ArrayList<>();

    // Create one worker per invocationCount
    for (int i = 0; i < testMethod.getInvocationCount(); i++) {
      // we use clones for reporting purposes
      ITestNGMethod clonedMethod = testMethod.clone();
      clones.add(clonedMethod);
      clonedMethod.setInvocationCount(1);
      clonedMethod.setThreadPoolSize(1);
      // The invocations run in parallel, so the firstTimeOnly @BeforeMethod and
      // lastTimeOnly @AfterMethod cannot be run inside an invocation (none of them is
      // guaranteed to be the "first"/"last"). They are run once around the pool below,
      // hence the clones must not run them.
      if (clonedMethod instanceof BaseTestMethod) {
        ((BaseTestMethod) clonedMethod).setSkipFirstAndLastTimeOnlyConfigs(true);
      }

      MethodInstance mi = new MethodInstance(clonedMethod);
      workers.add(
          new SingleTestMethodWorker(this, invoker, mi, parameters, testContext, m_classListeners));
    }

    // Run the firstTimeOnly @BeforeMethod once, before the pool starts, so it acts as a
    // barrier for every parallel invocation (GITHUB-426).
    invokeTimeOnlyConfigurations(testMethod, parameters, true);
    // The invocations share the failures that the successPercentage allows the method.
    PooledFailures failures = new PooledFailures(testMethod);
    clones.forEach(clone -> m_pooledFailures.put(clone, failures));
    List<ITestResult> results;
    try {
      results =
          runWorkers(testMethod, workers, testMethod.getThreadPoolSize(), groupMethods, parameters);
    } finally {
      clones.forEach(m_pooledFailures::remove);
      // Run the lastTimeOnly @AfterMethod once, after every invocation has completed.
      invokeTimeOnlyConfigurations(testMethod, parameters, false);
    }
    if (results.isEmpty()
        && clones.stream().anyMatch(TestNgMethodUtils::sawEmptyDataProvider)
        && m_configuration.getEmptyDataProviderBehavior() == EmptyDataProviderBehavior.SKIP) {
      // Every invocation found the data provider empty, so the method has nothing to show for
      // itself. Report that once. An invocation that did get rows keeps its own results.
      return Collections.singletonList(
          reportEmptyDataProvider(testMethod, testContext, System.currentTimeMillis()));
    }
    return results;
  }

  /**
   * Runs the firstTimeOnly @BeforeMethod (when {@code before} is {@code true}) or the
   * lastTimeOnly @AfterMethod (when {@code before} is {@code false}) exactly once for a parallel
   * {@code invocationCount}. Running them outside the thread pool turns them into a barrier, which
   * the per-invocation filtering inside the pool cannot provide.
   */
  private void invokeTimeOnlyConfigurations(
      ITestNGMethod testMethod, Map<String, String> parameters, boolean before) {
    ITestClass testClass = Utils.requireTestClassOf(testMethod);
    XmlSuite suite = m_testContext.getSuite().getXmlSuite();
    // The pool belongs to one test method, already bound to one instance. Walking every factory
    // instance would fire the other instances' first/last configurations as a side effect. A
    // wrapper around a non-BaseTestMethod has no index id, so compare the embedded instance
    // instead.
    // Skip on the index id before embedding: a lazy factory instance must not be built just to
    // discover it belongs to another pool.
    UUID wanted = TestNgMethodUtils.configInstanceId(testMethod);
    Object owner = wanted == null ? embeddedInstance(testMethod.getInstance()) : null;
    for (IObject.IdentifiableObject identifiable : IObject.objects(testClass, true)) {
      UUID instanceId = identifiable.getInstanceId();
      if (wanted != null && !wanted.equals(instanceId)) {
        continue;
      }
      // Config methods expose the embedded instance. The object list can still hold the
      // IParameterInfo a @Factory returned, and isSameInstance compares with equals.
      Object instance = IParameterInfo.embeddedInstance(identifiable.getInstance());
      if (wanted == null && !sameEmbeddedInstance(owner, instance)) {
        continue;
      }
      ITestNGMethod[] configMethods =
          before
              ? TestNgMethodUtils.filterFirstTimeOnlySetupMethods(
                  testMethod,
                  TestNgMethodUtils.filterBeforeTestMethods(
                      instance, testClass, CAN_RUN_FROM_CLASS, instanceId))
              : TestNgMethodUtils.filterLastTimeOnlyTeardownMethods(
                  testMethod,
                  TestNgMethodUtils.filterAfterTestMethods(
                      instance, testClass, CAN_RUN_FROM_CLASS, instanceId));
      if (configMethods.length == 0) {
        continue;
      }
      ConfigMethodArguments cfgArgs =
          new ConfigMethodArguments.Builder()
              .forTestClass(testClass)
              .forTestMethod(testMethod)
              .usingConfigMethodsAs(configMethods)
              .forSuite(suite)
              .usingParameters(parameters)
              .usingInstance(instance)
              .build();
      invoker.invokeConfigurations(cfgArgs);
    }
  }

  /**
   * Answers whether {@code candidate} is the embedded instance the pooled method belongs to. Used
   * only when the method has no index id. A null candidate is kept, which is what method
   * configuration filtering does.
   */
  private static boolean sameEmbeddedInstance(@Nullable Object owner, @Nullable Object candidate) {
    if (candidate == null) {
      return true;
    }
    return owner != null && candidate.equals(owner);
  }

  private static @Nullable Object embeddedInstance(@Nullable Object original) {
    if (original == null) {
      return null;
    }
    return IParameterInfo.embeddedInstance(original);
  }

  /**
   * Records and publishes the single skipped result that stands for a test method whose data
   * provider produced no row.
   */
  private ITestResult reportEmptyDataProvider(
      ITestNGMethod testMethod, ITestContext context, long start) {
    TestResult result = TestResult.newEndTimeAwareTestResult(testMethod, context, null, start);
    result.setStatus(ITestResult.SKIP);
    result.setParameters(new Object[0]);
    result.setHost(context.getHost());
    m_notifier.addSkippedTest(testMethod, result);
    runTestResultListener(result);
    return result;
  }

  private boolean resultsFrozen() {
    return m_testContext instanceof TestRunner && ((TestRunner) m_testContext).resultsFrozen();
  }

  private void markInvocationStarted(ITestNGMethod method) {
    if (m_testContext instanceof TestRunner) {
      ((TestRunner) m_testContext).markInvocationStarted(method);
    }
  }

  private void markInvocationFinished(ITestNGMethod method) {
    if (m_testContext instanceof TestRunner) {
      ((TestRunner) m_testContext).markInvocationFinished(method);
    }
  }

  private void collectResults(ITestNGMethod testMethod, ITestResult result) {
    if (m_testContext instanceof TestRunner) {
      // Admission already left in-flight. Record leftovers that listeners did not classify.
      ((TestRunner) m_testContext).classifyIfNeeded(result);
      return;
    }
    markInvocationFinished(testMethod);
    if (resultsFrozen()) {
      return;
    }
    // Collect the results
    int status = result.getStatus();
    if (ITestResult.SUCCESS == status) {
      m_notifier.addPassedTest(testMethod, result);
    } else if (ITestResult.SKIP == status) {
      m_notifier.addSkippedTest(testMethod, result);
    } else if (ITestResult.FAILURE == status) {
      m_notifier.addFailedTest(testMethod, result);
    } else if (ITestResult.SUCCESS_PERCENTAGE_FAILURE == status) {
      m_notifier.addFailedButWithinSuccessPercentageTest(testMethod, result);
    } else {
      assert false : "UNKNOWN STATUS:" + status;
    }
  }

  @Override
  public void invokeListenersForSkippedTestResult(ITestResult r, IInvokedMethod invokedMethod) {
    if (m_configuration.alwaysRunListeners()) {
      runInvokedMethodListeners(BEFORE_INVOCATION, invokedMethod, r);
      runInvokedMethodListeners(AFTER_INVOCATION, invokedMethod, r);
    }
    runTestResultListener(r);
  }

  private static void setTestStatus(ITestResult result, int status) {
    // set the test to success as long as the testResult hasn't been changed by the user via
    // Reporter.getCurrentTestResult
    if (result.getStatus() == ITestResult.STARTED) {
      result.setStatus(status);
    }
  }

  private static class StatusHolder {

    boolean handled = false;
    int originalStatus;
    int status;
  }

  private void handleInvocationResult(
      ITestNGMethod testMethod,
      ITestResult testResult,
      FailureContext failure,
      StatusHolder holder,
      boolean willRetry) {

    if (willRetry) {
      Object instance = testResult.getInstance();
      if (!failure.instances.contains(instance)) {
        failure.instances.add(instance);
      }
      testResult.setStatus(ITestResult.SKIP);
      testResult.setWasRetried(true);
    } else {
      testResult.setStatus(holder.status);
      if (holder.status == ITestResult.FAILURE && !holder.handled) {
        handleFailure(
            Objects.requireNonNull(
                testResult.getThrowable(), "a failed result records what it failed with"),
            testMethod,
            testResult,
            failure);
      }
    }
  }

  /**
   * Counts a failure of {@code testMethod} and classifies it against the successPercentage. A
   * data-driven method counts the failures of each row, by its index in the data provider. An
   * invocation of a method with a threadPoolSize counts with the other invocations of the method,
   * against its invocationCount.
   */
  private void handleFailure(
      Throwable throwable,
      ITestNGMethod testMethod,
      ITestResult testResult,
      FailureContext failure) {
    int count = failure.count.incrementAndGet();
    Map<Object, AtomicInteger> counter = failure.counter;
    int invocationCount = testMethod.getInvocationCount();
    PooledFailures pooled = m_pooledFailures.get(testMethod);
    if (pooled != null) {
      count = pooled.count.incrementAndGet();
      counter = pooled.counter;
      invocationCount = pooled.invocationCount;
    }
    if (testMethod.isDataDriven()) {
      count =
          counter.computeIfAbsent(rowOf(testResult), k -> new AtomicInteger()).incrementAndGet();
    }
    handleException(throwable, testMethod, testResult, count, invocationCount);
  }

  /**
   * The row of a result of a data-driven method: its index in the data provider. Two rows can print
   * alike, so their parameters as text would merge them. A result without an index falls back to
   * that text.
   */
  private static Object rowOf(ITestResult testResult) {
    int index = testResult.getParameterIndex();
    return index >= 0 ? (Object) index : Arrays.toString(testResult.getParameters());
  }

  /** The failures of the invocations of a method with a threadPoolSize. */
  private static final class PooledFailures {

    /** The invocationCount of the method. Each invocation runs as a clone with 1. */
    final int invocationCount;

    final AtomicInteger count = new AtomicInteger();
    final Map<Object, AtomicInteger> counter = new ConcurrentHashMap<>();

    PooledFailures(ITestNGMethod testMethod) {
      this.invocationCount = testMethod.getInvocationCount();
    }
  }

  private boolean shouldRetryTestMethod(
      ITestNGMethod testMethod,
      ITestResult testResult,
      FailureContext failure,
      StatusHolder holder) {
    IRetryAnalyzer retryAnalyzer = testMethod.getRetryAnalyzer(testResult);

    return retryAnalyzer != null
        && holder.status == ITestResult.FAILURE
        && failure.instances != null
        && retryAnalyzer.retry(testResult);
  }

  // pass both paramValues and paramIndex to be thread safe in case parallel=true + dataprovider.
  private ITestResult invokeMethod(
      TestMethodArguments arguments, XmlSuite suite, FailureContext failureContext) {
    // Every route in here rebuilds the arguments with the values for this one invocation; the
    // template object the invocation loop starts from never reaches this method.
    Object[] parameterValues = Objects.requireNonNull(arguments.getParameterValues());
    // Captured once. A sibling can increment the shared counter before this invocation looks its
    // own configuration failure up. Teardown runs after this invocation increments the counter, so
    // it uses the next value: a setup failure is recorded against this one and skips the test, not
    // @AfterMethod.
    int invocationCount = arguments.getTestMethod().getCurrentInvocationCount();
    int teardownCount = invocationCount + 1;
    TestResult testResult =
        TestResult.newTestResult(
            arguments.getTestMethod(), parameterValues, arguments.getParametersIndex());
    testResult.setHost(m_testContext.getHost());

    GroupConfigMethodArguments cfgArgs =
        new GroupConfigMethodArguments.Builder()
            .forTestMethod(arguments.getTestMethod())
            .withGroupConfigMethods(arguments.getGroupMethods())
            .withParameters(arguments.getParameters())
            .forInstance(arguments.getInstance())
            .build();
    invoker.invokeBeforeGroupsConfigurations(cfgArgs);

    ITestNGMethod[] setupConfigMethods =
        TestNgMethodUtils.filterSetupConfigurationMethods(
            arguments.getTestMethod(), arguments.getBeforeMethods());
    runConfigMethods(
        arguments,
        suite,
        testResult,
        setupConfigMethods,
        failureContext.ignoredFailureMark,
        invocationCount);

    long startTime = System.currentTimeMillis();
    InvokedMethod invokedMethod = new InvokedMethod(startTime, testResult);

    if (invoker.hasConfigurationFailureFor(
        null,
        arguments.getTestMethod(),
        arguments.getTestMethod().getGroups(),
        arguments.getTestClass(),
        arguments.getInstance(),
        failureContext.ignoredFailureMark,
        arguments.getParametersIndex(),
        invocationCount)) {
      Throwable exception =
          ExceptionUtils.getExceptionDetails(m_testContext, arguments.getInstance());
      ITestResult result =
          registerSkippedTestResult(
              arguments.getTestMethod(), System.currentTimeMillis(), exception, testResult);
      m_notifier.addSkippedTest(arguments.getTestMethod(), result);
      // The skip ends this call as a result does: with an invocationTimeOut, no invocation of the
      // batch is left to run.
      countInvocations(arguments.getTestMethod());
      invokedMethod = new InvokedMethod(startTime, result);
      invokeListenersForSkippedTestResult(result, invokedMethod);
      runAfterConfigurations(
          arguments, suite, result, failureContext.ignoredFailureMark, teardownCount, false);
      runAfterGroupsConfigurations(arguments);

      return result;
    }

    //
    // Create the ExtraOutput for this method
    //
    boolean skippedForDryRun = false;
    try {
      testResult =
          TestResult.newTestResultFrom(testResult, m_testContext, System.currentTimeMillis());
      // Recreate the invoked method object again, because we now have a new test result object
      invokedMethod = new InvokedMethod(invokedMethod.getDate(), testResult);

      testResult.setStatus(ITestResult.STARTED);

      Reporter.setCurrentTestResult(testResult);

      // Fix from ansgarkonermann
      // invokedMethod is used in the finally, which can be invoked if
      // any of the test listeners throws an exception, therefore,
      // invokedMethod must have a value before we get here
      if (!m_suiteState.isFailed()) {
        runTestResultListener(testResult);
      }

      log(3, "Invoking " + arguments.getTestMethod().getQualifiedName());
      runInvokedMethodListeners(BEFORE_INVOCATION, invokedMethod, testResult);
      if (testResult.getStatus() == ITestResult.SKIP) {
        return testResult;
      }

      if (arguments.getTestMethod() instanceof IInvocationStatus) {
        ((IInvocationStatus) arguments.getTestMethod()).setInvokedAt(invokedMethod.getDate());
      }

      Method thisMethod = arguments.getTestMethod().getConstructorOrMethod().requireMethod();

      if (RuntimeBehavior.isDryRun()) {
        skippedForDryRun = true;
        setTestStatus(testResult, ITestResult.SUCCESS);
        return testResult;
      }

      // If this method is a IHookable, invoke its run() method
      IHookable hookableInstance =
          IHookable.class.isAssignableFrom(arguments.getTestMethod().getRealClass())
              ? (IHookable) arguments.getInstance()
              : m_configuration.getHookable();

      boolean willfullyIgnored = false;
      markInvocationStarted(arguments.getTestMethod());
      if (MethodHelper.calculateTimeOut(arguments.getTestMethod()) <= 0) {
        if (hookableInstance != null) {
          willfullyIgnored =
              !MethodInvocationHelper.invokeHookable(
                  arguments.getInstance(),
                  parameterValues,
                  hookableInstance,
                  thisMethod,
                  testResult);
        } else {
          // Not a IHookable, invoke directly
          MethodInvocationHelper.invokeMethod(thisMethod, arguments.getInstance(), parameterValues);
        }
        if (!willfullyIgnored) {
          setTestStatus(testResult, ITestResult.SUCCESS);
        }
      } else {
        // Method with a timeout
        willfullyIgnored =
            !MethodInvocationHelper.invokeWithTimeout(
                m_configuration,
                arguments.getTestMethod(),
                arguments.getInstance(),
                parameterValues,
                testResult,
                hookableInstance);
      }
      boolean testStatusRemainedUnchanged = testResult.isNotRunning();
      boolean throwException = !RuntimeBehavior.ignoreCallbackInvocationSkips();
      if (throwException
          && hookableInstance != null
          && willfullyIgnored
          && testStatusRemainedUnchanged) {
        TestNotInvokedException tn = new TestNotInvokedException(arguments.getTestMethod());
        testResult.setThrowable(tn);
        setTestStatus(testResult, ITestResult.FAILURE);
      }
    } catch (InvocationTargetException ite) {
      testResult.setThrowable(ite.getCause());
      setTestStatus(testResult, ITestResult.FAILURE);
    } catch (ThreadExecutionException tee) { // wrapper for TestNGRuntimeException
      // The wrapper is only ever constructed around a cause that is already known to be present.
      Throwable cause = Objects.requireNonNull(tee.getCause());
      if (TestNGRuntimeException.class.equals(cause.getClass())) {
        testResult.setThrowable(cause.getCause());
      } else {
        testResult.setThrowable(cause);
      }
      setTestStatus(testResult, ITestResult.FAILURE);
    } catch (Throwable thr) { // covers the non-wrapper exceptions
      testResult.setThrowable(thr);
      int status = ITestResult.FAILURE;
      if (thr instanceof SkipException) {
        status = ITestResult.SKIP;
      }
      setTestStatus(testResult, status);
    } finally {
      // Set end time ASAP
      testResult.setEndMillis(System.currentTimeMillis());
      cleanInterruptStatus();
      ExpectedExceptionsHolder expectedExceptionClasses =
          new ExpectedExceptionsHolder(
              annotationFinder(),
              arguments.getTestMethod(),
              new RegexpExpectedExceptionsHolder(annotationFinder(), arguments.getTestMethod()));
      StatusHolder holder =
          considerExceptions(
              arguments.getTestMethod(),
              testResult,
              expectedExceptionClasses,
              failureContext,
              skippedForDryRun);
      // After considering exceptions, the test status may have gotten updated.
      // So lets update our test status with the latest status obtained from StatusHolder
      testResult.setStatus(holder.status);
      runInvokedMethodListeners(AFTER_INVOCATION, invokedMethod, testResult);
      updateStatusHolderAccordingToTestResult(testResult, holder);
      boolean willRetryMethod =
          shouldRetryTestMethod(arguments.getTestMethod(), testResult, failureContext, holder);
      handleInvocationResult(
          arguments.getTestMethod(), testResult, failureContext, holder, willRetryMethod);

      // If this method has a data provider and just failed, memorize the number
      // at which it failed.
      // Note: we're not exactly testing that this method has a data provider, just
      // that it has parameters, so might have to revisit this if bugs get reported
      // for the case where this method has parameters that don't come from a data
      // provider.
      // An invocation number identifies a row of THIS method's parameters, nothing else. The
      // instance a @Factory produced is a separate axis, recorded by FailedReporter as the
      // factory-instances attribute; writing it here used to overwrite the row index and make the
      // regenerated suite re-run the wrong ones.
      if (testResult.getThrowable() != null && parameterValues.length > 0 && !willRetryMethod) {
        arguments.getTestMethod().addFailedInvocationNumber(arguments.getParametersIndex());
      }

      //
      // Increment the invocation count for this method
      //
      countInvocations(arguments.getTestMethod());

      runTestResultListener(testResult);

      collectResults(arguments.getTestMethod(), testResult);

      runAfterConfigurations(
          arguments,
          suite,
          testResult,
          failureContext.ignoredFailureMark,
          teardownCount,
          willRetryMethod);
      if (!willRetryMethod) {
        runAfterGroupsConfigurations(arguments);
      }

      // Reset the test result last. If we do this too early, Reporter.log()
      // invocations from listeners will be discarded
      Reporter.setCurrentTestResult(null);
    }

    return testResult;
  }

  /**
   * Counts the invocations that one call of a test method stands for. With an {@code
   * invocationTimeOut}, one call runs all the {@code invocationCount} invocations, so it counts as
   * all of them, even when a setup failure, a failure or the time-out stops it before the last one.
   * Then a {@code lastTimeOnly} configuration method runs after the call, unless the call is to be
   * retried.
   *
   * <p>The count is the invocations whose result TestNG has, not the invocations that have ended.
   * After the time-out, an invocation that ignores the interrupt can still be running, and TestNG
   * does not wait for it.
   */
  private static void countInvocations(ITestNGMethod method) {
    int invocations = method.getInvocationTimeOut() > 0 ? method.getInvocationCount() : 1;
    for (int i = 0; i < invocations; i++) {
      method.incrementCurrentInvocationCount();
    }
  }

  private static void cleanInterruptStatus() {
    if (Thread.currentThread().isInterrupted()) {
      Thread.interrupted();
    }
  }

  /**
   * @param retrying whether the invocation is to be retried. Then a {@code lastTimeOnly}
   *     configuration method waits for the retry: what it releases can be needed by the retry, and
   *     it would run once more after the retry.
   */
  private void runAfterConfigurations(
      TestMethodArguments arguments,
      XmlSuite suite,
      ITestResult testResult,
      long ignoredFailureMark,
      int invocationCount,
      boolean retrying) {
    ITestNGMethod[] teardownConfigMethods =
        TestNgMethodUtils.filterTeardownConfigurationMethods(
            arguments.getTestMethod(), arguments.getAfterMethods(), retrying);
    runConfigMethods(
        arguments, suite, testResult, teardownConfigMethods, ignoredFailureMark, invocationCount);
  }

  private void runAfterGroupsConfigurations(TestMethodArguments arguments) {
    GroupConfigMethodArguments grpArgs =
        new GroupConfigMethodArguments.Builder()
            .forTestMethod(arguments.getTestMethod())
            .withGroupConfigMethods(arguments.getGroupMethods())
            .withParameters(arguments.getParameters())
            .forInstance(arguments.getInstance())
            .build();

    invoker.invokeAfterGroupsConfigurations(grpArgs);
  }

  private void runConfigMethods(
      TestMethodArguments arguments,
      XmlSuite suite,
      ITestResult testResult,
      ITestNGMethod[] configMethods,
      long ignoredFailureMark,
      int invocationCount) {
    ConfigMethodArguments cfgArgs =
        new ConfigMethodArguments.Builder()
            .forTestClass(arguments.getTestClass())
            .forTestMethod(arguments.getTestMethod())
            .usingConfigMethodsAs(configMethods)
            .forSuite(suite)
            .usingParameters(arguments.getParameters())
            .usingParameterValues(arguments.getParameterValues())
            .usingInstance(arguments.getInstance())
            .withResult(testResult)
            .ignoringFailuresUpTo(ignoredFailureMark)
            .withParametersIndex(arguments.getParametersIndex())
            .withInvocationCount(invocationCount)
            .build();
    invoker.invokeConfigurations(cfgArgs);
  }

  @Override
  public ITestResult registerSkippedTestResult(
      ITestNGMethod testMethod,
      long start,
      @Nullable Throwable throwable,
      Object[] parameterValues) {
    return registerSkippedTestResult(testMethod, start, throwable, parameterValues, null);
  }

  @Override
  public ITestResult registerSkippedTestResult(
      ITestNGMethod testMethod, long start, @Nullable Throwable throwable, ITestResult source) {
    return registerSkippedTestResult(testMethod, start, throwable, source.getParameters(), source);
  }

  private ITestResult registerSkippedTestResult(
      ITestNGMethod testMethod,
      long start,
      @Nullable Throwable throwable,
      Object[] parameterValues,
      @Nullable ITestResult source) {
    ITestResult result =
        TestResult.newEndTimeAwareTestResult(testMethod, m_testContext, throwable, start);
    if (source != null) {
      TestResult.copyAttributes(source, result);
    }
    // Everything the result is reported with is on it before anyone is told it started.
    result.setParameters(parameterValues);
    result.setStatus(ITestResult.STARTED);
    try {
      runTestResultListener(result);
    } catch (SkipException skippedByListener) {
      // The invocation does not run anyway. A listener may skip a test from onTestStart, and here
      // that leaves the test skipped, for the reason it already has. Let out of this method, the
      // exception made the caller report a failure, drop the rows still to come, or stop the run
      // (GITHUB-2721).
    }
    result.setStatus(TestResult.SKIP);
    Reporter.setCurrentTestResult(result);
    return result;
  }

  private static final AutoCloseableLock internalLock = new AutoCloseableLock();

  private StatusHolder considerExceptions(
      ITestNGMethod tm,
      ITestResult testResult,
      ExpectedExceptionsHolder exceptionsHolder,
      FailureContext failure,
      boolean skippedForDryRun) {
    try (AutoCloseableLock ignore = internalLock.lock()) {
      return considerExceptionsInternal(
          tm, testResult, exceptionsHolder, failure, skippedForDryRun);
    }
  }

  private StatusHolder considerExceptionsInternal(
      ITestNGMethod tm,
      ITestResult testResult,
      ExpectedExceptionsHolder exceptionsHolder,
      FailureContext failure,
      boolean skippedForDryRun) {
    StatusHolder holder = new StatusHolder();
    int status = testResult.getStatus();
    holder.handled = false;

    Throwable ite = testResult.getThrowable();
    if (status == ITestResult.FAILURE && ite != null) {

      //  Invocation caused an exception, see if the method was annotated with @ExpectedException
      if (exceptionsHolder != null) {
        if (exceptionsHolder.isExpectedException(ite)) {
          testResult.setStatus(ITestResult.SUCCESS);
          status = ITestResult.SUCCESS;
        } else {
          if (isSkipExceptionAndSkip(ite)) {
            status = ITestResult.SKIP;
          } else {
            testResult.setThrowable(exceptionsHolder.wrongException(ite));
            status = ITestResult.FAILURE;
          }
        }
      } else {
        handleFailure(ite, tm, testResult, failure);
        holder.handled = true;
        status = testResult.getStatus();
      }
    } else if (status != ITestResult.SKIP && exceptionsHolder != null && !skippedForDryRun) {
      TestException exception = exceptionsHolder.noException(tm);
      if (exception != null) {
        testResult.setThrowable(exception);
        status = ITestResult.FAILURE;
      }
    }
    holder.originalStatus = testResult.getStatus();
    holder.status = status;
    return holder;
  }

  private static void updateStatusHolderAccordingToTestResult(
      ITestResult testResult, StatusHolder holder) {
    if (holder.originalStatus != testResult.getStatus()) {
      holder.status = testResult.getStatus();
    }
  }

  private class MethodInvocationAgent {

    private final ITestContext context;
    private final List<ITestResult> result = new ArrayList<>();
    private final FailureContext failure = new FailureContext();
    private final ITestInvoker invoker;
    private final TestMethodArguments arguments;

    public MethodInvocationAgent(
        TestMethodArguments arguments, ITestInvoker invoker, ITestContext context) {
      this.arguments = arguments;
      this.invoker = invoker;
      this.context = context;
    }

    public List<ITestResult> getResult() {
      return result;
    }

    public int invoke(int invCount) {
      AtomicInteger invocationCount = new AtomicInteger(invCount);
      long start = System.currentTimeMillis();

      Map<String, String> allParameterNames = new HashMap<>();
      int verbose = context.getCurrentXmlTest().getVerbose();
      ParameterHandler handler =
          new ParameterHandler(
              m_configuration.getObjectFactory(),
              annotationFinder(),
              buildDataProviderHolder(),
              getParameterResolvers(),
              verbose);

      ParameterBag bag =
          handler.createParameters(
              arguments.getTestMethod(),
              arguments.getParameters(),
              allParameterNames,
              context,
              arguments.getInstance());

      if (bag.hasErrors()) {
        ITestResult tr = classifyParameterFailure(bag);
        reportUninvoked(arguments.getTestMethod(), tr);
        result.add(tr);
        return invocationCount.get();
      }

      ParameterHolder parameterHolder = Objects.requireNonNull(bag.parameterHolder);
      KeptRows allParameterValues = new KeptRows(parameterHolder.parameters);

      try {
        if (parameterHolder.origin == ParameterHolder.ParameterOrigin.ORIGIN_DATA_PROVIDER
            && !allParameterValues.hasNext()) {
          // Only record it. This invocation produced nothing, but a later one may still get rows,
          // and the skipped result stands for the method rather than for one invocation - so the
          // caller reports it, once, and only if the method produced no result at all.
          TestNgMethodUtils.markEmptyDataProviderSeen(arguments.getTestMethod());
          if (m_configuration.getEmptyDataProviderBehavior() == EmptyDataProviderBehavior.SKIP) {
            return invocationCount.get();
          }
        }

        IMethodRunner runner = this.invoker.getRunner();
        if (bag.runInParallel()) {
          List<ITestResult> parallel =
              runner.runInParallel(
                  arguments,
                  this.invoker,
                  context,
                  invocationCount,
                  failure,
                  allParameterValues,
                  m_skipFailedInvocationCounts);
          result.addAll(parallel);
        } else {
          List<ITestResult> sequential =
              runner.runInSequence(
                  arguments,
                  this.invoker,
                  context,
                  invocationCount,
                  failure,
                  allParameterValues,
                  m_skipFailedInvocationCounts);
          result.addAll(sequential);
        }
        if (parameterHolder.origin == ParameterHolder.ParameterOrigin.ORIGIN_DATA_PROVIDER
            && !allParameterValues.keptARow()) {
          // No row reached the runner: the indices leave out each row that the data provider
          // returned, or it returned none. For this method, both are a data provider with no row,
          // so the caller reports the method as it reports an empty data provider.
          TestNgMethodUtils.markEmptyDataProviderSeen(arguments.getTestMethod());
        }
      } catch (Throwable cause) {
        ITestResult r =
            TestResult.newEndTimeAwareTestResult(
                arguments.getTestMethod(), m_testContext, cause, start);
        Optional.ofNullable(Reporter.getCurrentTestResult())
            .ifPresent(it -> TestResult.copyAttributes(it, r));
        r.setStatus(TestResult.FAILURE);
        result.add(r);
        // Record the failure before notifying listeners: we get here because something threw, and
        // if that something was a listener it is about to throw again, which would skip the
        // registration and drop the failure from the exit status. See GITHUB-3238.
        m_notifier.addFailedTest(arguments.getTestMethod(), r);
        runTestResultListener(r);
      } finally {
        // The runners above consume the iterator synchronously (runInParallel blocks until every
        // invocation has completed), so by this point the data provider has been fully drained or
        // abandoned and it is safe to release any resource backing it.
        parameterHolder.close();
      }
      return invocationCount.get();
    }
  }

  /**
   * Passes on the rows of a data provider, and records whether one of them is not {@code null}. A
   * {@code null} row is a row that the indices leave out, as {@code FilteredParameters} explains.
   */
  private static final class KeptRows implements Iterator<Object @Nullable []> {

    private final Iterator<Object @Nullable []> rows;
    private boolean keptARow;

    KeptRows(Iterator<Object @Nullable []> rows) {
      this.rows = rows;
    }

    @Override
    public boolean hasNext() {
      return rows.hasNext();
    }

    @Override
    public Object @Nullable [] next() {
      Object @Nullable [] next = rows.next();
      if (next != null) {
        keptARow = true;
      }
      return next;
    }

    /** @return {@code true} when {@link #next()} returned a row that is not {@code null}. */
    boolean keptARow() {
      return keptARow;
    }
  }
}
