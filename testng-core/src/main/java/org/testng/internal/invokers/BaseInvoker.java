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

class BaseInvoker {

  private final Collection<IInvokedMethodListener> m_invokedMethodListeners;
  protected final ITestResultNotifier m_notifier;
  protected final ITestContext m_testContext;
  protected final SuiteRunState m_suiteState;
  protected IConfiguration m_configuration;

  // This object essentially represents the instance to which a BeforeTest|AfterTest
  // method belongs to. Currently TestNG handles this with a null value.
  // Instead we now would be using this special object.
  protected final Object NULL_OBJECT = new Object();

  private final ISuiteRunnerListener suiteRunner;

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

  protected IAnnotationFinder annotationFinder() {
    return m_configuration.getAnnotationFinder();
  }

  public IConfiguration getConfiguration() {
    return m_configuration;
  }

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
    // For BEFORE_INVOCATION method, still run as insert order, but regarding AFTER_INVOCATION, it
    // should be reverse order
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
   * An exception was thrown by the test, determine if this method should be marked as a failure or
   * as failure_but_within_successPercentage. The failure is within the success percentage while the
   * failures, this one included, leave at least successPercentage percent of invocationCount to
   * succeed.
   *
   * <p>{@code failureCount} is the number of failures of the method so far, this one included. For
   * a data-driven method, it is the number of failures with the same parameters.
   */
  protected void handleException(
      Throwable throwable, ITestNGMethod testMethod, ITestResult testResult, int failureCount) {
    handleException(
        throwable, testMethod, testResult, failureCount, testMethod.getInvocationCount());
  }

  /**
   * As {@link #handleException(Throwable, ITestNGMethod, ITestResult, int)}, with the
   * invocationCount the failures are counted against. An invocation of a method with a
   * threadPoolSize runs as a clone with an invocationCount of 1, and passes the invocationCount of
   * the method.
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

  protected boolean isSkipExceptionAndSkip(Throwable ite) {
    return SkipException.class.isAssignableFrom(ite.getClass()) && ((SkipException) ite).isSkip();
  }

  static void log(int level, String s) {
    Utils.log("Invoker " + Thread.currentThread().hashCode(), level, s);
  }
}
