package org.testng.internal.invokers;

import java.util.Collection;
import org.testng.IInvokedMethod;
import org.testng.IInvokedMethodListener;
import org.testng.ISuiteRunnerListener;
import org.testng.ITestContext;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.SkipException;
import org.testng.SuiteRunState;
import org.testng.internal.IConfiguration;
import org.testng.internal.ITestResultNotifier;
import org.testng.internal.ListenerOrderDeterminer;
import org.testng.internal.Utils;
import org.testng.internal.annotations.IAnnotationFinder;

/**
 * The base class of the test invoker and the configuration invoker. It keeps the objects that both
 * use, runs the invoked-method listeners, and decides the status of a method that threw.
 */
class BaseInvoker {

  private final Collection<IInvokedMethodListener> m_invokedMethodListeners;
  /** The object that records the results and gives the listeners of the {@code <test>}. */
  protected final ITestResultNotifier m_notifier;

  /** The context of the {@code <test>} that this invoker runs. */
  protected final ITestContext m_testContext;

  /**
   * The record of whether a {@code @BeforeSuite} or {@code @AfterSuite} method failed or was
   * skipped.
   */
  protected final SuiteRunState m_suiteState;

  /** The configuration of the run. */
  protected IConfiguration m_configuration;

  /**
   * The key that stands for "no test instance" in the failure records of {@code ConfigInvoker}. A
   * call with no instance uses it, such as a call that runs the {@code @BeforeTest} methods. The
   * records are {@code ConcurrentHashMap} objects, which do not accept a {@code null} key.
   */
  protected final Object NULL_OBJECT = new Object();

  private final ISuiteRunnerListener suiteRunner;

  /**
   * Creates an invoker.
   *
   * @param notifier the object that records the results of the {@code <test>}.
   * @param invokedMethodListeners the {@link IInvokedMethodListener} listeners to run around each
   *     invocation.
   * @param testContext the context of the {@code <test>}.
   * @param suiteState the record of whether a {@code @BeforeSuite} or {@code @AfterSuite} method
   *     failed or was skipped.
   * @param configuration the configuration of the run.
   * @param suiteRunner the suite runner. It gets a call before and after each invocation that runs
   *     the listeners.
   */
  public BaseInvoker(
      ITestResultNotifier notifier,
      Collection<IInvokedMethodListener> invokedMethodListeners,
      ITestContext testContext,
      SuiteRunState suiteState,
      IConfiguration configuration,
      ISuiteRunnerListener suiteRunner) {
    this.m_notifier = notifier;
    this.m_invokedMethodListeners = invokedMethodListeners;
    this.m_testContext = testContext;
    this.m_suiteState = suiteState;
    this.m_configuration = configuration;
    this.suiteRunner = suiteRunner;
  }

  /**
   * Returns the annotation finder of the run.
   *
   * @return the annotation finder.
   */
  protected IAnnotationFinder annotationFinder() {
    return m_configuration.getAnnotationFinder();
  }

  /**
   * Returns the configuration of the run.
   *
   * @return the configuration.
   */
  public IConfiguration getConfiguration() {
    return m_configuration;
  }

  /**
   * Runs the {@link IInvokedMethodListener} listeners for one invocation. When there are no
   * listeners, it does nothing, and the suite runner gets no call either.
   *
   * <p>Before the invocation, it calls the suite runner first, then the listeners in the order of
   * {@link ListenerOrderDeterminer#order}. After the invocation, it calls the listeners in the
   * order of {@link ListenerOrderDeterminer#reversedOrder}, then the suite runner.
   *
   * <p>When a listener throws a {@link SkipException}, the result becomes {@link ITestResult#SKIP}
   * with that exception, and the next listeners still run. Any other exception from a listener
   * stops the loop and goes to the caller.
   *
   * @param listenerMethod which listener method to call: before or after the invocation.
   * @param invokedMethod the invocation.
   * @param testResult the result of the invocation.
   */
  protected void runInvokedMethodListeners(
      InvokedMethodListenerMethod listenerMethod,
      IInvokedMethod invokedMethod,
      ITestResult testResult) {
    if (noListenersPresent()) {
      return;
    }

    InvokedMethodListenerInvoker invoker =
        new InvokedMethodListenerInvoker(
            listenerMethod, testResult, Utils.requireTestContextOf(testResult));
    // Before the invocation, the listeners run in their order. After it, they run in the order of
    // ListenerOrderDeterminer.reversedOrder.
    boolean isAfterInvocation = InvokedMethodListenerMethod.AFTER_INVOCATION == listenerMethod;
    Collection<IInvokedMethodListener> listeners =
        isAfterInvocation
            ? ListenerOrderDeterminer.reversedOrder(
                m_invokedMethodListeners, m_configuration.getListenerComparator())
            : ListenerOrderDeterminer.order(
                m_invokedMethodListeners, m_configuration.getListenerComparator());
    if (!isAfterInvocation) {
      suiteRunner.beforeInvocation(invokedMethod, testResult);
    }
    for (IInvokedMethodListener currentListener : listeners) {
      try {
        invoker.invokeListener(currentListener, invokedMethod);
      } catch (SkipException e) {
        String msg =
            String.format(
                "Caught a [%s] exception from one of listeners %s. Will mark [%s()] as SKIPPED.",
                SkipException.class.getSimpleName(),
                currentListener.getClass().getName(),
                invokedMethod.getTestMethod().getQualifiedName());
        Utils.warn(msg);
        testResult.setStatus(ITestResult.SKIP);
        testResult.setThrowable(e);
      }
    }
    if (isAfterInvocation) {
      suiteRunner.afterInvocation(invokedMethod, testResult);
    }
  }

  private boolean noListenersPresent() {
    return (m_invokedMethodListeners == null) || m_invokedMethodListeners.isEmpty();
  }

  /**
   * Sets the status of a method that threw. The status is {@link
   * ITestResult#SUCCESS_PERCENTAGE_FAILURE} when the failures still leave at least {@code
   * successPercentage} percent of the invocationCount of the method to pass. Otherwise it is {@link
   * ITestResult#FAILURE}.
   *
   * <p>When {@code testResult} has no throwable yet, it also sets {@code throwable} on it.
   *
   * @param throwable the exception that the method threw.
   * @param testMethod the method.
   * @param testResult the result to update.
   * @param failureCount the number of failures of the method so far, this one included. For a
   *     data-driven method, it is the number of failures of the same row.
   */
  protected void handleException(
      Throwable throwable, ITestNGMethod testMethod, ITestResult testResult, int failureCount) {
    handleException(
        throwable, testMethod, testResult, failureCount, testMethod.getInvocationCount());
  }

  /**
   * Does the same as {@link #handleException(Throwable, ITestNGMethod, ITestResult, int)}, but
   * counts the failures against {@code invocationCount}. An invocation of a method with a
   * threadPoolSize runs as a clone with an invocationCount of 1. So the caller passes the
   * invocationCount of the original method.
   *
   * @param throwable the exception that the method threw.
   * @param testMethod the method.
   * @param testResult the result to update.
   * @param failureCount the number of failures so far, this one included.
   * @param invocationCount the number of invocations that the failures are counted against.
   */
  protected void handleException(
      Throwable throwable,
      ITestNGMethod testMethod,
      ITestResult testResult,
      int failureCount,
      int invocationCount) {
    if (throwable != null && testResult.getThrowable() == null) {
      testResult.setThrowable(throwable);
    }
    int successPercentage = testMethod.getSuccessPercentage();
    long failuresAllowed = (100L - successPercentage) * invocationCount / 100;

    if (failureCount <= failuresAllowed) {
      testResult.setStatus(ITestResult.SUCCESS_PERCENTAGE_FAILURE);
    } else {
      testResult.setStatus(ITestResult.FAILURE);
    }
  }

  /**
   * Returns whether {@code ite} must make the method skipped instead of failed. That is the case
   * for a {@link SkipException} whose {@link SkipException#isSkip()} returns {@code true}.
   *
   * @param ite the exception that the method threw.
   * @return {@code true} when TestNG must report the method as skipped.
   */
  protected boolean isSkipExceptionAndSkip(Throwable ite) {
    return SkipException.class.isAssignableFrom(ite.getClass()) && ((SkipException) ite).isSkip();
  }

  static void log(int level, String s) {
    Utils.log("Invoker " + Thread.currentThread().hashCode(), level, s);
  }
}
