package org.testng.internal.invokers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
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
 * The worker runs the {@code @AfterClass} methods of a test instance after the last test method of
 * the instance. It does not read the deprecated after-class map of {@link ClassMethodMap}, and it
 * does not add to it.
 */
public class TestMethodWorkerAfterClassTest {

  @Test(description = "GITHUB-3665")
  public void afterClassRunsAfterTheLastTestMethodOfTheInstance() {
    Fixture fixture = new Fixture(2);

    fixture.finish(0);
    verify(fixture.configInvoker, never()).invokeConfigurations(any());

    fixture.finish(1);
    ArgumentCaptor<ConfigMethodArguments> arguments =
        ArgumentCaptor.forClass(ConfigMethodArguments.class);
    verify(fixture.configInvoker).invokeConfigurations(arguments.capture());
    assertThat(arguments.getValue().getInstance()).isSameAs(fixture.instance);
    assertThat(arguments.getValue().getConfigMethods()).containsExactly(fixture.afterClass);
  }

  @Test(description = "GITHUB-3665")
  @SuppressWarnings("deprecation")
  public void afterClassRunsWhenTheAfterClassMapHoldsTheInstance() {
    Fixture fixture = new Fixture(1);
    Set<Object> instances = Collections.singleton(fixture.instance);
    fixture.classMethodMap.getInvokedAfterClassMethods().put(fixture.testClass, instances);

    fixture.finish(0);

    verify(fixture.configInvoker).invokeConfigurations(any());
  }

  @Test(description = "GITHUB-3665")
  @SuppressWarnings("deprecation")
  public void theWorkerAddsNothingToTheAfterClassMap() {
    Fixture fixture = new Fixture(1);

    fixture.finish(0);

    verify(fixture.configInvoker).invokeConfigurations(any());
    assertThat(fixture.classMethodMap.getInvokedAfterClassMethods()).isEmpty();
  }

  /** One test instance, its test methods and the worker that runs them. */
  private static final class Fixture {
    private final Object instance = new Object();
    private final ITestNGMethod afterClass = mock(ITestNGMethod.class);
    private final AfterClassConfigInfo testClass;
    private final List<IMethodInstance> methods = new ArrayList<>();
    private final ClassMethodMap classMethodMap;
    private final IConfigInvoker configInvoker = mock(IConfigInvoker.class);
    private final TestMethodWorker worker;

    Fixture(int testMethodCount) {
      UUID instanceId = UUID.randomUUID();
      testClass = new AfterClassConfigInfo(instanceId, afterClass);
      List<ITestNGMethod> testMethods = new ArrayList<>();
      for (int i = 0; i < testMethodCount; i++) {
        BaseTestMethod testMethod = mock(BaseTestMethod.class);
        when(testMethod.getInstanceId()).thenReturn(instanceId);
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

    /** Does what the worker does after the test method at {@code index} runs. */
    void finish(int index) {
      worker.invokeAfterClassMethods(testClass, methods.get(index));
    }
  }

  /** Gives one {@code @AfterClass} method to one test instance. */
  private static final class AfterClassConfigInfo extends NoOpTestClass
      implements ITestClassConfigInfo {
    private final UUID instanceId;
    private final ITestNGMethod afterClass;

    AfterClassConfigInfo(UUID instanceId, ITestNGMethod afterClass) {
      this.instanceId = instanceId;
      this.afterClass = afterClass;
    }

    @Override
    public List<ITestNGMethod> getInstanceAfterClassMethods(@Nullable UUID id) {
      return instanceId.equals(id) ? List.of(afterClass) : List.of();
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
