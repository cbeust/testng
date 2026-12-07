package org.testng.internal.invokers;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.jspecify.annotations.Nullable;
import org.mockito.ArgumentCaptor;
import org.testng.ClassMethodMap;
import org.testng.IClassListener;
import org.testng.IMethodInstance;
import org.testng.ISuite;
import org.testng.ITestClass;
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
 * The worker runs the {@code @AfterClass} methods of a test instance after the last test method of
 * the instance. When they start, the worker records the instance in the after-class map of {@link
 * ClassMethodMap}. The worker does not read that map to decide if the methods run.
 */
public class TestMethodWorkerAfterClassTest {

  @Test(description = "GITHUB-3665")
  public void theInstanceIsNotRecordedBeforeItsLastTestMethodEnds() {
    Fixture fixture = new Fixture(1, 2);
    Object instance = fixture.instances.get(0);

    fixture.finish(0, 0);
    assertThat(fixture.recorded()).isEmpty();
    verify(fixture.configInvoker, never()).invokeConfigurations(any());

    fixture.finish(0, 1);
    assertThat(fixture.recorded()).hasSize(1).first().isSameAs(instance);
    ArgumentCaptor<ConfigMethodArguments> arguments =
        ArgumentCaptor.forClass(ConfigMethodArguments.class);
    verify(fixture.configInvoker).invokeConfigurations(arguments.capture());
    assertThat(arguments.getValue().getInstance()).isSameAs(instance);
    assertThat(arguments.getValue().getConfigMethods()).containsExactly(fixture.afterClass);
  }

  @Test(description = "GITHUB-3665")
  public void theInstanceIsRecordedWhenItsAfterClassMethodsStart() {
    Fixture fixture = new Fixture(1, 1);
    Object instance = fixture.instances.get(0);
    List<String> seen = new ArrayList<>();
    fixture.listeners.add(
        new IClassListener() {
          @Override
          public void onAfterClass(ITestClass testClass) {
            seen.add("onAfterClass, recorded: " + fixture.recorded().contains(instance));
          }
        });
    doAnswer(
            invocation ->
                seen.add("@AfterClass, recorded: " + fixture.recorded().contains(instance)))
        .when(fixture.configInvoker)
        .invokeConfigurations(any());

    fixture.finish(0, 0);

    assertThat(seen)
        .containsExactlyInAnyOrder("onAfterClass, recorded: true", "@AfterClass, recorded: true");
  }

  @Test(description = "GITHUB-3665")
  public void equalInstancesAreRecordedSeparately() {
    Fixture fixture = new Fixture(2, 1);
    assertThat(fixture.instances.get(0)).isEqualTo(fixture.instances.get(1));

    fixture.finish(0, 0);
    fixture.finish(1, 0);

    assertThat(fixture.recorded())
        .hasSize(2)
        .anySatisfy(instance -> assertThat(instance).isSameAs(fixture.instances.get(0)))
        .anySatisfy(instance -> assertThat(instance).isSameAs(fixture.instances.get(1)));
    verify(fixture.configInvoker, times(2)).invokeConfigurations(any());
  }

  @Test(description = "GITHUB-3665")
  public void concurrentWorkersRecordEveryInstance() throws Exception {
    int count = 16;
    Fixture fixture = new Fixture(count, 1);
    // The barrier releases all the workers at the same time, so they add to the set together.
    CyclicBarrier start = new CyclicBarrier(count);
    ExecutorService pool = Executors.newFixedThreadPool(count);
    try {
      List<Future<?>> workers = new ArrayList<>();
      for (int i = 0; i < count; i++) {
        int index = i;
        workers.add(
            pool.submit(
                () -> {
                  start.await(10, SECONDS);
                  fixture.finish(index, 0);
                  return null;
                }));
      }
      for (Future<?> worker : workers) {
        worker.get(10, SECONDS);
      }
    } finally {
      pool.shutdownNow();
    }

    Set<Object> recorded = fixture.recorded();
    assertThat(recorded).hasSize(count);
    for (Object expected : fixture.instances) {
      assertThat(recorded).anySatisfy(instance -> assertThat(instance).isSameAs(expected));
    }
    verify(fixture.configInvoker, times(count)).invokeConfigurations(any());
  }

  @Test(description = "GITHUB-3665")
  public void afterClassRunsWhenTheAfterClassMapAlreadyHoldsTheInstance() {
    Fixture fixture = new Fixture(1, 1);
    Object instance = fixture.instances.get(0);
    Set<Object> instances = new HashSet<>();
    instances.add(instance);
    fixture.classMethodMap.getInvokedAfterClassMethods().put(fixture.testClass, instances);

    fixture.finish(0, 0);

    ArgumentCaptor<ConfigMethodArguments> arguments =
        ArgumentCaptor.forClass(ConfigMethodArguments.class);
    verify(fixture.configInvoker).invokeConfigurations(arguments.capture());
    assertThat(arguments.getValue().getInstance()).isSameAs(instance);
  }

  @Test(description = "GITHUB-3665")
  public void afterClassRunsWhenTheAfterClassSetDoesNotSupportAdd() {
    Fixture fixture = new Fixture(1, 1);
    Object instance = fixture.instances.get(0);
    fixture
        .classMethodMap
        .getInvokedAfterClassMethods()
        .put(fixture.testClass, Collections.emptySet());
    List<ITestClass> listenerCalls = new ArrayList<>();
    fixture.listeners.add(
        new IClassListener() {
          @Override
          public void onAfterClass(ITestClass testClass) {
            listenerCalls.add(testClass);
          }
        });

    fixture.finish(0, 0);

    assertThat(listenerCalls).containsExactly(fixture.testClass);
    ArgumentCaptor<ConfigMethodArguments> arguments =
        ArgumentCaptor.forClass(ConfigMethodArguments.class);
    verify(fixture.configInvoker).invokeConfigurations(arguments.capture());
    assertThat(arguments.getValue().getInstance()).isSameAs(instance);
  }

  /**
   * Equal test instances of one test class, the test methods of each instance, and one worker for
   * each instance. All the workers share one {@link ClassMethodMap}, as in a parallel run.
   */
  private static final class Fixture {
    private final ITestNGMethod afterClass = mock(ITestNGMethod.class);
    private final AfterClassConfigInfo testClass = new AfterClassConfigInfo(afterClass);
    private final List<Object> instances = new ArrayList<>();
    private final List<List<IMethodInstance>> methods = new ArrayList<>();
    private final List<TestMethodWorker> workers = new ArrayList<>();
    // The workers keep a reference to this list, so a test can add a listener after it builds
    // the fixture.
    private final List<IClassListener> listeners = new ArrayList<>();
    private final ClassMethodMap classMethodMap;
    private final IConfigInvoker configInvoker = mock(IConfigInvoker.class);

    Fixture(int instanceCount, int testMethodCount) {
      List<ITestNGMethod> allTestMethods = new ArrayList<>();
      for (int i = 0; i < instanceCount; i++) {
        Object instance = new EqualInstance();
        UUID instanceId = UUID.randomUUID();
        testClass.instanceIds.add(instanceId);
        List<IMethodInstance> methodsOfInstance = new ArrayList<>();
        for (int j = 0; j < testMethodCount; j++) {
          BaseTestMethod testMethod = mock(BaseTestMethod.class);
          when(testMethod.getInstanceId()).thenReturn(instanceId);
          when(testMethod.getInstance()).thenReturn(instance);
          when(testMethod.getTestClass()).thenReturn(testClass);
          when(testMethod.getEnabled()).thenReturn(true);
          allTestMethods.add(testMethod);
          methodsOfInstance.add(new MethodInstance(testMethod));
        }
        instances.add(instance);
        methods.add(methodsOfInstance);
      }
      classMethodMap = new ClassMethodMap(allTestMethods, null);

      when(configInvoker.getConfiguration()).thenReturn(mock(IConfiguration.class));
      ISuite suite = mock(ISuite.class);
      when(suite.getXmlSuite()).thenReturn(new XmlSuite());
      ITestContext context = mock(ITestContext.class);
      when(context.getSuite()).thenReturn(suite);
      for (List<IMethodInstance> methodsOfInstance : methods) {
        workers.add(
            new TestMethodWorker(
                mock(ITestInvoker.class),
                configInvoker,
                methodsOfInstance,
                Collections.emptyMap(),
                mock(ConfigurationGroupMethods.class),
                classMethodMap,
                context,
                listeners));
      }
    }

    /**
     * Does what the worker of an instance does after the test method at {@code methodIndex} runs.
     */
    void finish(int instanceIndex, int methodIndex) {
      workers
          .get(instanceIndex)
          .invokeAfterClassMethods(testClass, methods.get(instanceIndex).get(methodIndex));
    }

    /** Returns the instances that the after-class map holds for the test class. */
    Set<Object> recorded() {
      return classMethodMap.getInvokedAfterClassMethods().getOrDefault(testClass, Set.of());
    }
  }

  /** Every instance equals every other one, as with the equal {@code @Factory} instances. */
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

  /** Gives one {@code @AfterClass} method to each test instance of the fixture. */
  private static final class AfterClassConfigInfo extends NoOpTestClass
      implements ITestClassConfigInfo {
    private final Set<UUID> instanceIds = new HashSet<>();
    private final ITestNGMethod afterClass;

    AfterClassConfigInfo(ITestNGMethod afterClass) {
      this.afterClass = afterClass;
    }

    @Override
    public List<ITestNGMethod> getInstanceAfterClassMethods(@Nullable UUID id) {
      return instanceIds.contains(id) ? List.of(afterClass) : List.of();
    }

    @Override
    public List<ITestNGMethod> getAllBeforeClassMethods() {
      throw new UnsupportedOperationException("not reached while running @AfterClass methods");
    }

    @Override
    public List<ITestNGMethod> getAllAfterClassMethods() {
      throw new UnsupportedOperationException("not reached while running @AfterClass methods");
    }

    @Override
    public List<ITestNGMethod> getInstanceBeforeClassMethods(@Nullable UUID id) {
      throw new UnsupportedOperationException("not reached while running @AfterClass methods");
    }
  }
}
