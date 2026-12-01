package org.testng.dependent.samples.issue3201;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import org.testng.annotations.Test;

/**
 * A method with two dependencies: a pattern that names a method of {@link RegexUpstreamSample}, and
 * a method of its own class. Only the pattern misses the exact-name lookup of {@code
 * DependencyMap}.
 */
public class RegexDependentSample {

  public static final List<String> EVENTS = new CopyOnWriteArrayList<>();

  private static volatile CountDownLatch finishStarted = new CountDownLatch(1);

  public static void reset() {
    EVENTS.clear();
    finishStarted = new CountDownLatch(1);
  }

  static CountDownLatch finishStarted() {
    return finishStarted;
  }

  @Test
  public void prepare() {
    EVENTS.add("prepare:start");
    EVENTS.add("prepare:end");
  }

  @Test(
      dependsOnMethods = {
        "org.testng.dependent.samples.issue3201.RegexUpstreamSample.setu[p]",
        "prepare"
      })
  public void finish() {
    EVENTS.add("finish:start");
    finishStarted.countDown();
    EVENTS.add("finish:end");
  }
}
