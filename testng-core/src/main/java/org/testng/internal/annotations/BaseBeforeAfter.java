package org.testng.internal.annotations;

import org.jspecify.annotations.Nullable;

/**
 * Holds the values of a before or after configuration annotation, such as {@code @BeforeClass}. No
 * class in TestNG extends or creates it. TestNG uses {@link ConfigurationAnnotation} instead.
 */
public class BaseBeforeAfter extends TestOrConfiguration implements IBaseBeforeAfter {

  private boolean m_alwaysRun = false;
  private boolean m_inheritGroups = true;
  private String[] m_beforeGroups = {};
  private String[] m_afterGroups = {};
  private @Nullable String m_description;

  /** @return the description */
  @Override
  public @Nullable String getDescription() {
    return m_description;
  }

  /** @param description the description to set */
  @Override
  public void setDescription(@Nullable String description) {
    m_description = description;
  }

  /**
   * Sets the {@code alwaysRun} value. It is {@code false} by default.
   *
   * @param alwaysRun the value.
   */
  public void setAlwaysRun(boolean alwaysRun) {
    m_alwaysRun = alwaysRun;
  }

  /**
   * Sets whether the method takes the groups of the class-level {@code @Test}. It is {@code true}
   * by default.
   *
   * @param inheritGroups the value.
   */
  public void setInheritGroups(boolean inheritGroups) {
    m_inheritGroups = inheritGroups;
  }

  @Override
  public boolean getAlwaysRun() {
    return m_alwaysRun;
  }

  @Override
  public boolean getInheritGroups() {
    return m_inheritGroups;
  }

  /**
   * Returns the groups that the method runs after.
   *
   * @return the groups, empty by default.
   */
  public String[] getAfterGroups() {
    return m_afterGroups;
  }

  /**
   * Sets the groups that the method runs after.
   *
   * @param afterGroups the groups.
   */
  public void setAfterGroups(String[] afterGroups) {
    m_afterGroups = afterGroups;
  }

  /**
   * Returns the groups that the method runs before.
   *
   * @return the groups, empty by default.
   */
  public String[] getBeforeGroups() {
    return m_beforeGroups;
  }

  /**
   * Sets the groups that the method runs before.
   *
   * @param beforeGroups the groups.
   */
  public void setBeforeGroups(String[] beforeGroups) {
    m_beforeGroups = beforeGroups;
  }
}
