package org.testng.internal.invokers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.management.LockInfo;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.jspecify.annotations.Nullable;
import org.mockito.ArgumentCaptor;
import org.testng.ClassMethodMap;
import org.testng.IMethodInstance;
import org.testng.ISuite;
import org.testng.ITestContext;
import org.testng.ITestNGMethod;
import org.testng.annotations.Test;
import org.testng.internal.BaseTestMethod;
import org.testng.internal.ConfigurationGroupMethods;
import org.testng.internal.IConfiguration;
import org.testng.internal.ITestClassConfigInfo;
import org.testng.internal.MethodInstance;
import org.testng.internal.NoOpTestClass;
import org.testng.xml.XmlSuite;

/**
 * The worker adds each test instance to a set before it runs the {@code @BeforeClass} methods of
 * the instance. All instances of a test class share that set. The worker locks each instance on its
 * own, so the workers of two instances can add to the set at the same time. The set must
 * synchronize on its own monitor.
 *
 * <p>This test checks that monitor, not thread safety in general. If the worker changes to a
 * different thread-safe set, change this test too.
 */
public class TestMethodWorkerBeforeClassTest {

  /** The longest time that the test waits for the thread of the second instance, at each step. */
  private static final long WAIT_MILLIS = 10_000;

  @Test(description = "GITHUB-3666", timeOut = 30_000)
  public void theWorkerOfAnotherInstanceWaitsForTheMonitorOfTheSet() throws InterruptedException {
    Fixture fixture = new Fixture();
    fixture.start(0);
    Set<Object> instances =
        Objects.requireNonNull(
            fixture.classMethodMap.getInvokedBeforeClassMethods().get(fixture.testClass));

    // Hold the monitor of the set. If the set is synchronized, the worker of the second instance
    // blocks on that monitor. If it is not, the worker adds the instance and ends.
    Thread second = new Thread(() -> fixture.start(1), "GITHUB-3666 second instance");
    // A daemon thread does not keep the JVM alive if the cleanup below cannot end it.
    second.setDaemon(true);
    try {
      boolean blocked;
      synchronized (instances) {
        second.start();
        blocked = waitUntilBlockedOn(second, instances);
      }
      second.join(WAIT_MILLIS);

      assertThat(blocked)
          .as("the worker of the second instance waited for the monitor of the set")
          .isTrue();
      assertThat(second.isAlive())
          .as("the worker of the second instance ended within %d ms", WAIT_MILLIS)
          .isFalse();
      assertThat(instances).hasSize(2);
      ArgumentCaptor<ConfigMethodArguments> arguments =
          ArgumentCaptor.forClass(ConfigMethodArguments.class);
      verify(fixture.configInvoker, times(2)).invokeConfigurations(arguments.capture());
      // The two instances are equal, so compare them by identity.
      assertThat(arguments.getAllValues().get(0).getInstance()).isSameAs(fixture.instances.get(0));
      assertThat(arguments.getAllValues().get(1).getInstance()).isSameAs(fixture.instances.get(1));
    } finally {
      // The monitor is free here. If the thread still runs, interrupt it and wait for it to end.
      if (second.isAlive()) {
        second.interrupt();
        second.join(WAIT_MILLIS);
      }
    }
  }

  /**
   * Waits until the thread blocks on the monitor, or ends.
   *
   * @return {@code true} when the thread blocks on the monitor, {@code false} when it ends first.
   * @throws AssertionError when the thread does neither within {@link #WAIT_MILLIS}.
   * @throws InterruptedException when the current thread is interrupted while it waits.
   */
  private static boolean waitUntilBlockedOn(Thread thread, Object monitor)
      throws InterruptedException {
    ThreadMXBean threads = ManagementFactory.getThreadMXBean();
    long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(WAIT_MILLIS);
    while (true) {
      if (Thread.interrupted()) {
        throw new InterruptedException("interrupted while waiting for " + thread.getName());
      }
      if (System.nanoTime() - deadline > 0) {
        throw new AssertionError(
            thread.getName()
                + " did not block on the monitor and did not end within "
                + WAIT_MILLIS
                + " ms");
      }
      ThreadInfo info = threads.getThreadInfo(thread.getId());
      if (info == null || info.getThreadState() == Thread.State.TERMINATED) {
        return false;
      }
      LockInfo lock = info.getLockInfo();
      if (info.getThreadState() == Thread.State.BLOCKED
          && lock != null
          && lock.getIdentityHashCode() == System.identityHashCode(monitor)
          && lock.getClassName().equals(monitor.getClass().getName())) {
        return true;
      }
      Thread.onSpinWait();
    }
  }

  /** Two equal test instances of one test class, one test method each, and the worker. */
  private static final class Fixture {
    private final List<Object> instances = List.of(new EqualInstance(), new EqualInstance());
    private final BeforeClassConfigInfo testClass = new BeforeClassConfigInfo();
    private final List<IMethodInstance> methods = new ArrayList<>();
    private final ClassMethodMap classMethodMap;
    private final IConfigInvoker configInvoker = mock(IConfigInvoker.class);
    private final TestMethodWorker worker;

    Fixture() {
      List<ITestNGMethod> testMethods = new ArrayList<>();
      for (Object instance : instances) {
        BaseTestMethod testMethod = mock(BaseTestMethod.class);
        when(testMethod.getInstanceId()).thenReturn(UUID.randomUUID());
        when(testMethod.getInstance()).thenReturn(instance);
        when(testMethod.getTestClass()).thenReturn(testClass);
        when(testMethod.getEnabled()).thenReturn(true);
        testMethods.add(testMethod);
        methods.add(new MethodInstance(testMethod));
      }
      classMethodMap = new ClassMethodMap(testMethods, null);

      when(configInvoker.getConfiguration()).thenReturn(mock(IConfiguration.class));
      ISuite suite = mock(ISuite.class);
      when(suite.getXmlSuite()).thenReturn(new XmlSuite());
      ITestContext context = mock(ITestContext.class);
      when(context.getSuite()).thenReturn(suite);
      worker =
          new TestMethodWorker(
              mock(ITestInvoker.class),
              configInvoker,
              methods,
              Collections.emptyMap(),
              mock(ConfigurationGroupMethods.class),
              classMethodMap,
              context,
              Collections.emptyList());
    }

    /** Does what the worker does before the test method at {@code index} runs. */
    void start(int index) {
      worker.invokeBeforeClassMethods(testClass, methods.get(index));
    }
  }

  /** Every instance equals every other one, as two equal {@code @Factory} instances can. */
  private static final class EqualInstance {
    @Override
    public boolean equals(Object other) {
      return other instanceof EqualInstance;
    }

    @Override
    public int hashCode() {
      return 0;
    }
  }

  /** Gives no {@code @BeforeClass} methods to the test instances. */
  private static final class BeforeClassConfigInfo extends NoOpTestClass
      implements ITestClassConfigInfo {
    @Override
    public List<ITestNGMethod> getInstanceBeforeClassMethods(@Nullable UUID id) {
      return List.of();
    }

    @Override
    public List<ITestNGMethod> getAllBeforeClassMethods() {
      throw new UnsupportedOperationException("not reached while running @BeforeClass methods");
    }

    @Override
    public List<ITestNGMethod> getAllAfterClassMethods() {
      throw new UnsupportedOperationException("not reached while running @BeforeClass methods");
    }

    @Override
    public List<ITestNGMethod> getInstanceAfterClassMethods(@Nullable UUID id) {
      throw new UnsupportedOperationException("not reached while running @BeforeClass methods");
    }
  }
}
