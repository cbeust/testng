package org.testng.internal.annotations;

import org.testng.annotations.IConfigurationAnnotation;

/**
 * Holds the values of a configuration annotation, for example {@code @BeforeSuite}. The flags tell
 * which kind of configuration method it is.
 *
 * <p>The tag factory creates one for each configuration annotation on a method. {@link
 * AnnotationHelper#findConfiguration(IAnnotationFinder, org.testng.internal.ConstructorOrMethod)}
 * merges them into one. An annotation transformer can change the values.
 */
public class ConfigurationAnnotation extends TestOrConfiguration
    implements IConfigurationAnnotation,
        IBeforeSuite,
        IAfterSuite,
        IBeforeTest,
        IAfterTest,
        IBeforeGroups,
        IAfterGroups,
        IBeforeClass,
        IAfterClass,
        IBeforeMethod,
        IAfterMethod {

  private boolean m_beforeTestClass = false;
  private boolean m_afterTestClass = false;
  private boolean m_beforeTestMethod = false;
  private boolean m_afterTestMethod = false;
  private boolean m_beforeTest = false;
  private boolean m_afterTest = false;
  private boolean m_beforeSuite = false;
  private boolean m_afterSuite = false;
  private boolean m_alwaysRun = false;
  private boolean m_inheritGroups = true;
  private boolean m_isBeforeGroups = false;
  private boolean m_isAfterGroups = false;
  private String[] m_beforeGroups = {};
  private String[] m_afterGroups = {};
  private String[] m_groupFilters = {};
  private boolean m_isFakeConfiguration;
  private boolean m_firstTimeOnly = false;
  private boolean m_lastTimeOnly = false;
  private boolean m_ignoreFailure = false;

  /** Creates an annotation with no kind set and the default values. */
  public ConfigurationAnnotation() {}

  /**
   * Sets whether the annotation is for an {@code @AfterSuite} method.
   *
   * @param afterSuite {@code true} for such a method.
   */
  public void setAfterSuite(boolean afterSuite) {
    m_afterSuite = afterSuite;
  }

  /**
   * Sets whether the annotation is for an {@code @AfterTest} method.
   *
   * @param afterTest {@code true} for such a method.
   */
  public void setAfterTest(boolean afterTest) {
    m_afterTest = afterTest;
  }

  /**
   * Sets whether the annotation is for an {@code @AfterClass} method.
   *
   * @param afterTestClass {@code true} for such a method.
   */
  public void setAfterTestClass(boolean afterTestClass) {
    m_afterTestClass = afterTestClass;
  }

  /**
   * Sets whether the annotation is for an {@code @AfterMethod} method.
   *
   * @param afterTestMethod {@code true} for such a method.
   */
  public void setAfterTestMethod(boolean afterTestMethod) {
    m_afterTestMethod = afterTestMethod;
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
   * Sets whether the annotation is for a {@code @BeforeSuite} method.
   *
   * @param beforeSuite {@code true} for such a method.
   */
  public void setBeforeSuite(boolean beforeSuite) {
    m_beforeSuite = beforeSuite;
  }

  /**
   * Sets whether the annotation is for a {@code @BeforeTest} method.
   *
   * @param beforeTest {@code true} for such a method.
   */
  public void setBeforeTest(boolean beforeTest) {
    m_beforeTest = beforeTest;
  }

  /**
   * Sets whether the annotation is for a {@code @BeforeClass} method.
   *
   * @param beforeTestClass {@code true} for such a method.
   */
  public void setBeforeTestClass(boolean beforeTestClass) {
    m_beforeTestClass = beforeTestClass;
  }

  /**
   * Sets whether the annotation is for a {@code @BeforeMethod} method.
   *
   * @param beforeTestMethod {@code true} for such a method.
   */
  public void setBeforeTestMethod(boolean beforeTestMethod) {
    m_beforeTestMethod = beforeTestMethod;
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

  /**
   * Sets whether the annotation is for a {@code @BeforeGroups} method.
   *
   * @param isBeforeGroups {@code true} for such a method.
   */
  public void setIsBeforeGroups(boolean isBeforeGroups) {
    m_isBeforeGroups = isBeforeGroups;
  }

  /**
   * Sets whether the annotation is for an {@code @AfterGroups} method.
   *
   * @param isAfterGroups {@code true} for such a method.
   */
  public void setIsAfterGroups(boolean isAfterGroups) {
    m_isAfterGroups = isAfterGroups;
  }

  @Override
  public boolean isBeforeGroups() {
    return m_isBeforeGroups;
  }

  @Override
  public boolean isAfterGroups() {
    return m_isAfterGroups;
  }

  @Override
  public boolean getBeforeTestClass() {
    return m_beforeTestClass;
  }

  @Override
  public boolean getAfterTestClass() {
    return m_afterTestClass;
  }

  @Override
  public boolean getBeforeTestMethod() {
    return m_beforeTestMethod;
  }

  @Override
  public boolean getAfterTestMethod() {
    return m_afterTestMethod;
  }

  @Override
  public boolean getBeforeSuite() {
    return m_beforeSuite;
  }

  @Override
  public boolean getAfterSuite() {
    return m_afterSuite;
  }

  @Override
  public boolean getBeforeTest() {
    return m_beforeTest;
  }

  @Override
  public boolean getAfterTest() {
    return m_afterTest;
  }

  @Override
  public boolean getAlwaysRun() {
    return m_alwaysRun;
  }

  @Override
  public boolean getInheritGroups() {
    return m_inheritGroups;
  }

  @Override
  public String[] getAfterGroups() {
    return m_afterGroups;
  }

  /**
   * Sets the groups that an {@code @AfterGroups} method runs after.
   *
   * @param afterGroups the groups.
   */
  public void setAfterGroups(String[] afterGroups) {
    m_afterGroups = afterGroups;
  }

  @Override
  public String[] getBeforeGroups() {
    return m_beforeGroups;
  }

  /**
   * Sets the groups that a {@code @BeforeGroups} method runs before.
   *
   * @param beforeGroups the groups.
   */
  public void setBeforeGroups(String[] beforeGroups) {
    m_beforeGroups = beforeGroups;
  }

  @Override
  public String[] getGroupFilters() {
    return m_groupFilters;
  }

  void setGroupFilters(String[] groupFilters) {
    m_groupFilters = groupFilters;
  }

  /**
   * Marks the annotation as made from a {@code @BeforeXXX} or {@code @AfterXXX} annotation. TestNG
   * always sets it to {@code true}.
   *
   * @param b {@code true} for such an annotation.
   */
  public void setFakeConfiguration(boolean b) {
    m_isFakeConfiguration = b;
  }

  @Override
  public boolean isFakeConfiguration() {
    return m_isFakeConfiguration;
  }

  /**
   * Sets the {@code firstTimeOnly} value of a {@code @BeforeMethod} method.
   *
   * @param f {@code true} to run the method only before the first invocation of a test method.
   */
  public void setFirstTimeOnly(boolean f) {
    m_firstTimeOnly = f;
  }

  /**
   * Tells whether a {@code @BeforeMethod} method runs only before the first invocation of a test
   * method.
   *
   * @return the {@code firstTimeOnly} value, {@code false} by default.
   */
  public boolean isFirstTimeOnly() {
    return m_firstTimeOnly;
  }

  /**
   * Sets the {@code lastTimeOnly} value of an {@code @AfterMethod} method.
   *
   * @param f {@code true} to run the method only after the last invocation of a test method.
   */
  public void setLastTimeOnly(boolean f) {
    m_lastTimeOnly = f;
  }

  /**
   * Tells whether an {@code @AfterMethod} method runs only after the last invocation of a test
   * method.
   *
   * @return the {@code lastTimeOnly} value, {@code false} by default.
   */
  public boolean isLastTimeOnly() {
    return m_lastTimeOnly;
  }

  @Override
  public boolean isIgnoreFailure() {
    return m_ignoreFailure;
  }

  /**
   * Sets the {@code ignoreFailure} value. Only {@code @BeforeTest}, {@code @BeforeClass} and
   * {@code @BeforeMethod} have it.
   *
   * @param ignoreFailure the value.
   */
  public void setIgnoreFailure(boolean ignoreFailure) {
    this.m_ignoreFailure = ignoreFailure;
  }
}
