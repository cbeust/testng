package org.testng.internal.annotations;

import org.jspecify.annotations.Nullable;
import org.testng.annotations.ITestOrConfiguration;

/**
 * The values that all before and after configuration annotations share. {@link IBeforeSuite},
 * {@link IAfterSuite} and the other such types extend it. {@link ConfigurationAnnotation} holds the
 * values.
 */
public interface IBaseBeforeAfter extends ITestOrConfiguration {
  /** Whether methods on this class/method are enabled. */
  @Override
  boolean getEnabled();

  /** The list of groups this class/method belongs to. */
  @Override
  String[] getGroups();

  /**
   * The list of groups this method depends on. Every method member of one of these groups is
   * guaranteed to have been invoked before this method. Furthermore, if any of these methods was
   * not a SUCCESS, this test method will not be run and will be flagged as a SKIP.
   */
  @Override
  String[] getDependsOnGroups();

  /**
   * The list of methods this method depends on. There is no guarantee on the order on which the
   * methods depended upon will be run, but you are guaranteed that all these methods will be run
   * before the test method that contains this annotation is run. Furthermore, if any of these
   * methods was not a SUCCESS, this test method will not be run and will be flagged as a SKIP.
   *
   * <p>If some of these methods have been overloaded, all the overloaded versions will be run.
   */
  @Override
  String[] getDependsOnMethods();

  /**
   * Returns the {@code alwaysRun} value. When it is {@code true}:
   *
   * <ul>
   *   <li>The included and excluded groups of the run do not remove the method. A
   *       {@code @BeforeGroups} or {@code @AfterGroups} method still runs only when the run
   *       includes a test method of its target groups. The {@code @AfterGroups} method runs even
   *       when TestNG skips that test method.
   *   <li>An after method runs even after an earlier configuration method failed or was skipped. It
   *       still does not run when it is disabled, or when a method named in its {@code
   *       dependsOnMethods} did not pass. A {@code dependsOnGroups} value does not stop it.
   * </ul>
   *
   * @return the value, {@code false} by default.
   */
  boolean getAlwaysRun();

  /**
   * Tells whether the method belongs to the groups of the class-level {@code @Test}, when there is
   * one.
   *
   * @return the value. It is {@code true} by default, but {@code false} for {@code @BeforeGroups}
   *     and {@code @AfterGroups}.
   */
  boolean getInheritGroups();

  /**
   * The description for this method. The string used will appear in the HTML report and also on
   * standard output if verbose &gt; 2.
   */
  @Override
  @Nullable
  String getDescription();

  /**
   * Returns {@code false}. TestNG does not call this method. It reads the {@code ignoreFailure}
   * value through {@link org.testng.annotations.IConfigurationAnnotation#isIgnoreFailure()}.
   *
   * @return {@code false}.
   */
  default boolean ignoreFailure() {
    return false;
  }
}
