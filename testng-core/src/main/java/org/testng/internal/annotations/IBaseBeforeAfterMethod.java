package org.testng.internal.annotations;

/** The values that {@code @BeforeMethod} and {@code @AfterMethod} share. */
public interface IBaseBeforeAfterMethod extends IBaseBeforeAfter {
  /**
   * Returns the {@code onlyForGroups} value. The method runs only for a test method that belongs to
   * one of these groups. The names must match exactly.
   *
   * @return the groups. An empty array means each test method.
   */
  String[] getGroupFilters();
}
