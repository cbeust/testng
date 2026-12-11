package org.testng.dependent.samples.pattern;

import org.testng.annotations.Test;

/** The value names init1, which the class inherits, through the name of the class itself. */
public class InheritedThroughTestClassSample extends InheritedPatternBase {

  @Test(
      dependsOnMethods =
          "org.testng.dependent.samples.pattern.InheritedThroughTestClassSample.init1")
  public void run() {}
}
