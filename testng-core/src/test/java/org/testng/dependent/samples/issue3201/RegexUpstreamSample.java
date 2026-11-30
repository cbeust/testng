package org.testng.dependent.samples.issue3201;

import java.util.concurrent.TimeUnit;
import org.testng.annotations.Test;

/** The other class that {@link RegexDependentSample#finish()} depends on. */
public class RegexUpstreamSample {

  @Test
  public void setup() throws InterruptedException {
    RegexDependentSample.EVENTS.add("setup:start");
    // A dependent that starts while this method runs ends the wait at once, so the overlap is
    // recorded every time. In the right order the wait times out, and the dependent starts after.
    RegexDependentSample.finishStarted().await(1, TimeUnit.SECONDS);
    RegexDependentSample.EVENTS.add("setup:end");
  }
}
