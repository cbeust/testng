package org.testng.dependent.samples.issue3626;

import static org.assertj.core.api.Assertions.fail;

import org.testng.annotations.Test;

/**
 * Holds the nested test class that {@link NestedBaseSubclassSample} and {@link
 * NestedBaseInheritingSample} extend.
 */
public class NestedBaseOwner {

  public static class Base {

    /** Fails on an instance of {@code Base} only, so the copy that a subclass inherits passes. */
    @Test
    public void prepare() {
      if (getClass() == Base.class) {
        fail("Base.prepare failed on purpose");
      }
    }
  }
}
