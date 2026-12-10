package org.testng.dependent.samples.issue3679;

import org.testng.annotations.Test;

/**
 * Regex target matched alongside {@link org.testng.dependent.samples.issue3679.sub.Target} because
 * a dot in a regular expression matches an underscore (GITHUB-3679).
 */
@SuppressWarnings("TypeName")
public class sub_Target {

  @Test
  public void prep() {}
}
