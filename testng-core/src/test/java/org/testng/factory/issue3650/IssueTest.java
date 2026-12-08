package org.testng.factory.issue3650;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import org.testng.IClassListener;
import org.testng.IInvokedMethod;
import org.testng.IInvokedMethodListener;
import org.testng.ITestClass;
import org.testng.ITestResult;
import org.testng.TestNG;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.factory.samples.issue3650.EqualInstancesSample;
import org.testng.xml.XmlSuite.ParallelMode;
import test.SimpleBaseTest;

/**
 * Each {@code @Factory} instance runs its own {@code @BeforeClass} and {@code @AfterClass} methods
 * once, also when the instance equals another instance.
 */
public class IssueTest extends SimpleBaseTest {

  @DataProvider
  public static Object[][] modes() {
    List<Object[]> modes = new ArrayList<>();
    for (boolean lazy : new boolean[] {false, true}) {
      for (ParallelMode parallel :
          new ParallelMode[] {
            ParallelMode.NONE, ParallelMode.INSTANCES, ParallelMode.CLASSES, ParallelMode.METHODS
          }) {
        modes.add(new Object[] {lazy, parallel});
      }
    }
    return modes.toArray(new Object[0][]);
  }

  @Test(description = "GITHUB-3650", dataProvider = "modes")
  public void eachEqualInstanceRunsItsOwnClassConfiguration(boolean lazy, ParallelMode parallel) {
    TestNG testng = create(EqualInstancesSample.class);
    testng.setLazyFactoryInstantiation(lazy);
    testng.setParallel(parallel);
    testng.setThreadCount(3);
    MethodsByInstance listener = new MethodsByInstance();
    testng.addListener(listener);
    testng.run();

    assertThat(testng.getStatus()).isZero();
    assertThat(listener.methods).containsOnlyKeys("first", "second", "third");
    listener.methods.forEach(
        (name, methods) -> {
          assertThat(methods).as(name).hasSize(4).startsWith("beforeClass").endsWith("afterClass");
          assertThat(methods.subList(1, 3))
              .as(name)
              .containsExactlyInAnyOrder("testOne", "testTwo");
        });
  }

  @DataProvider
  public static Object[][] concurrentModes() {
    // In these modes, the workers of the instances can run at the same time. With NONE and CLASSES,
    // the instances of the sample run one after another, so the workers never meet at the barrier.
    List<Object[]> modes = new ArrayList<>();
    for (boolean lazy : new boolean[] {false, true}) {
      for (ParallelMode parallel :
          new ParallelMode[] {ParallelMode.INSTANCES, ParallelMode.METHODS}) {
        modes.add(new Object[] {lazy, parallel});
      }
    }
    return modes.toArray(new Object[0][]);
  }

  @Test(description = "GITHUB-3666", dataProvider = "concurrentModes")
  public void eachEqualInstanceRunsItsOwnClassConfigurationWhileTheOthersDo(
      boolean lazy, ParallelMode parallel) {
    int instanceCount = EqualInstancesSample.names().length;
    TestNG testng = create(EqualInstancesSample.class);
    testng.setLazyFactoryInstantiation(lazy);
    testng.setParallel(parallel);
    // One thread for each test method. A worker that waits for the lock of its own instance then
    // cannot keep the worker of another instance away from the barrier.
    testng.setThreadCount(instanceCount * 2);
    WaitForAllInstances barrier = new WaitForAllInstances(instanceCount);
    MethodsByInstance listener = new MethodsByInstance();
    testng.addListener(barrier);
    testng.addListener(listener);
    testng.run();

    assertThat(barrier.failures).as("the workers of all instances met at the barrier").isEmpty();
    assertThat(barrier.arrivals).hasValue(instanceCount);
    assertThat(testng.getStatus()).isZero();
    assertThat(listener.methods).containsOnlyKeys("first", "second", "third");
    listener.methods.forEach(
        (name, methods) -> {
          assertThat(methods).as(name).hasSize(4).startsWith("beforeClass").endsWith("afterClass");
          assertThat(methods.subList(1, 3))
              .as(name)
              .containsExactlyInAnyOrder("testOne", "testTwo");
        });
  }

  /**
   * Holds each worker in {@code onBeforeClass} until the workers of all instances arrive there.
   *
   * <p>The worker calls {@code onBeforeClass} from {@code invokeBeforeClassMethods}, after it adds
   * the instance to the set that all instances of the test class share. When the workers of all
   * instances meet here, they are in that method at the same time, so no lock keeps them apart. The
   * barrier comes after the add, so it does not make the adds themselves overlap.
   */
  public static class WaitForAllInstances implements IClassListener {

    private static final int TIMEOUT_SECONDS = 10;

    private final CyclicBarrier barrier;
    private final AtomicInteger arrivals = new AtomicInteger();
    private final Queue<Exception> failures = new ConcurrentLinkedQueue<>();

    public WaitForAllInstances(int instanceCount) {
      barrier = new CyclicBarrier(instanceCount);
    }

    @Override
    public void onBeforeClass(ITestClass testClass) {
      arrivals.incrementAndGet();
      try {
        barrier.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        failures.add(e);
      } catch (BrokenBarrierException | TimeoutException e) {
        failures.add(e);
      }
    }
  }

  /** Records the methods that start on each test instance, in the order they start. */
  public static class MethodsByInstance implements IInvokedMethodListener {

    // The instances are all equal, so the map uses their names as keys.
    private final Map<String, List<String>> methods = new ConcurrentHashMap<>();

    @Override
    public void beforeInvocation(IInvokedMethod method, ITestResult testResult) {
      String name = ((EqualInstancesSample) testResult.getInstance()).getName();
      methods
          .computeIfAbsent(name, key -> Collections.synchronizedList(new ArrayList<>()))
          .add(method.getTestMethod().getMethodName());
    }
  }
}
