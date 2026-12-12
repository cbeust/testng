package org.testng.internal.invokers;

import java.util.Optional;
import java.util.concurrent.Callable;
import org.jspecify.annotations.Nullable;
import org.testng.IHookable;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.internal.ConstructorOrMethod;

/** A Runnable Method invoker. */
public class InvokeMethodRunnable implements Callable<Boolean> {
  private final ITestNGMethod m_method;
  private final Object m_instance;
  private final Object[] m_parameters;
  private final @Nullable IHookable m_hookable;
  private final ITestResult m_testResult;

  /**
   * The wall-clock time at which the worker thread actually started executing the method body, or
   * {@code -1} if it has not started yet. Used to tell apart a genuinely slow test method from a
   * time-out exhausted by thread scheduling / pool start-up overhead.
   */
  private volatile long m_executionStartMillis = -1;

  /** Set by {@link #stop()}. Read before each invocation starts. */
  private volatile boolean m_stopped;

  public InvokeMethodRunnable(
      ITestNGMethod thisMethod,
      Object instance,
      Object[] parameters,
      @Nullable IHookable hookable,
      ITestResult testResult) {
    m_method = thisMethod;
    m_instance = instance;
    m_parameters = parameters;
    m_hookable = hookable;
    m_testResult = testResult;
  }

  public boolean run() throws TestNGRuntimeException {
    try {
      return call();
    } catch (Exception e) {
      throw new TestNGRuntimeException(e);
    }
  }

  private boolean runOne() {
    boolean invoked;
    RuntimeException t = null;
    try {
      ConstructorOrMethod m = m_method.getConstructorOrMethod();
      if (m_hookable == null) {
        invoked = true;
        MethodInvocationHelper.invokeMethod(m.requireMethod(), m_instance, m_parameters);
      } else {
        invoked =
            MethodInvocationHelper.invokeHookable(
                m_instance, m_parameters, m_hookable, m.requireMethod(), m_testResult);
      }
    } catch (Throwable e) {
      invoked = true;
      Throwable cause = Optional.ofNullable(e.getCause()).orElse(e);
      t = new TestNGRuntimeException(cause);
    }
    if (null != t) {
      Thread.currentThread().interrupt();
      throw t;
    }
    return invoked;
  }

  /**
   * @return the wall-clock time (in milliseconds) at which the worker thread started executing the
   *     method body, or {@code -1} if it never started.
   */
  public long getExecutionStartMillis() {
    return m_executionStartMillis;
  }

  @Override
  public Boolean call() throws Exception {
    m_executionStartMillis = System.currentTimeMillis();
    // This method does not change the invocation count. TestInvoker counts the invocations when it
    // has the result, so an invocation that ends after the time-out cannot change the count.
    // With an invocationTimeOut, one call runs all the invocations. Otherwise it runs one.
    int invocations = m_method.getInvocationTimeOut() > 0 ? m_method.getInvocationCount() : 1;
    boolean flag = true;
    for (int i = 0; flag && i < invocations && !m_stopped; i++) {
      flag = runOne();
    }
    return flag;
  }

  /**
   * Stops this call from starting invocations. TestNG calls it when the time-out expires and it
   * stops waiting for the call.
   *
   * <p>The stop is cooperative. The worker reads the flag before each invocation, without a lock,
   * so after this method returns, at most one invocation can still start: the one whose check came
   * before the flag was set. An invocation that has already started runs to its end, and TestNG
   * waits for neither of them. An invocation that ignores the interrupt can thus still be running
   * when TestNG records the time-out and runs the teardown configuration methods.
   */
  public void stop() {
    m_stopped = true;
  }

  public static class TestNGRuntimeException extends RuntimeException {

    private static final long serialVersionUID = -8619899270785596231L;

    public TestNGRuntimeException(Throwable rootCause) {
      super(rootCause);
    }
  }
}
