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

  /** Set when TestNG stops waiting for this call, after which no invocation starts. */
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
    boolean flag = true;
    if (m_method.getInvocationTimeOut() > 0) {
      for (int i = 0; flag && !m_stopped && i < m_method.getInvocationCount(); i++) {
        flag = runOne();
      }
    } else {
      flag = runOne();
    }
    return flag;
  }

  /**
   * Lets no other invocation of this call start. TestNG calls it when the time-out expires and it
   * stops waiting for this call.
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
