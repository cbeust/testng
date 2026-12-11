package org.testng.dependent.samples.issue3679;

import org.testng.annotations.Test;

/** Its {@code mainHelper} is the method that {@link SelfExclusionRegexSample#main} depends on. */
public class SelfExclusionRegexBase {

  @Test
  public void mainHelper() {}
}
