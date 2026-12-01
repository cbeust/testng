package org.testng.factory.issue3650;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.testng.IInvokedMethod;
import org.testng.IInvokedMethodListener;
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
