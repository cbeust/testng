package org.testng.internal;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.testng.ITestClass;
import org.testng.ITestNGMethod;
import org.testng.xml.XmlClass;
import org.testng.xml.XmlTest;

/**
 * A test class that only holds the methods, the instances and the tags that it gets. It finds
 * nothing itself.
 *
 * <p>{@code org.testng.TestClass} extends it. TestNG also uses it for the test class of a
 * {@code @Factory} method. A cloned test method gets one too, as the copy of its test class.
 */
public class NoOpTestClass implements ITestClass, IObject {

  /** The class of the test, or {@code null} before {@link #setTestClass(Class)}. */
  protected @Nullable Class<?> m_testClass = null;

  /** The {@code @BeforeClass} methods. */
  protected List<ITestNGMethod> m_beforeClassMethods = new ArrayList<>();
  /** The {@code @BeforeMethod} methods. */
  protected List<ITestNGMethod> m_beforeTestMethods = new ArrayList<>();
  /** The test methods. */
  protected ITestNGMethod[] m_testMethods = new ITestNGMethod[0];
  /** The {@code @AfterClass} methods. */
  protected List<ITestNGMethod> m_afterClassMethods = new ArrayList<>();
  /** The {@code @AfterMethod} methods. */
  protected List<ITestNGMethod> m_afterTestMethods = new ArrayList<>();
  /** The {@code @BeforeSuite} methods. */
  protected List<ITestNGMethod> m_beforeSuiteMethods = new ArrayList<>();
  /** The {@code @AfterSuite} methods. */
  protected List<ITestNGMethod> m_afterSuiteMethods = new ArrayList<>();
  /** The {@code @BeforeTest} methods. */
  protected List<ITestNGMethod> m_beforeTestConfMethods = new ArrayList<>();
  /** The {@code @AfterTest} methods. */
  protected List<ITestNGMethod> m_afterTestConfMethods = new ArrayList<>();
  /** The {@code @BeforeGroups} methods. */
  protected ITestNGMethod[] m_beforeGroupsMethods = new ITestNGMethod[0];
  /** The {@code @AfterGroups} methods. */
  protected List<ITestNGMethod> m_afterGroupsMethods = new ArrayList<>();

  private final IdentifiableObject[] m_instances;
  private final long[] m_instanceHashes;

  private final @Nullable XmlTest m_xmlTest;
  private final @Nullable XmlClass m_xmlClass;

  /**
   * Creates an empty test class. Call {@link #setTestClass(Class)} before {@link #getRealClass()}.
   */
  protected NoOpTestClass() {
    m_instances = new IdentifiableObject[0];
    m_instanceHashes = new long[0];
    m_xmlTest = null;
    m_xmlClass = null;
  }

  /**
   * Creates a copy of {@code testClass}. The copy has the class, the configuration methods, the
   * instances and the tags of {@code testClass}. It has no test methods.
   *
   * @param testClass the test class to copy. The copy reads its instances, and so creates them when
   *     they do not exist yet.
   */
  public NoOpTestClass(ITestClass testClass) {
    m_testClass = testClass.getRealClass();
    m_beforeSuiteMethods = List.of(testClass.getBeforeSuiteMethods());
    m_beforeTestConfMethods = List.of(testClass.getBeforeTestConfigurationMethods());
    m_beforeGroupsMethods = testClass.getBeforeGroupsMethods();
    m_beforeClassMethods = List.of(testClass.getBeforeClassMethods());
    m_beforeTestMethods = List.of(testClass.getBeforeTestMethods());
    m_afterSuiteMethods = List.of(testClass.getAfterSuiteMethods());
    m_afterTestConfMethods = List.of(testClass.getAfterTestConfigurationMethods());
    m_afterGroupsMethods = List.of(testClass.getAfterGroupsMethods());
    m_afterClassMethods = List.of(testClass.getAfterClassMethods());
    m_afterTestMethods = List.of(testClass.getAfterTestMethods());
    m_instances = IObject.objects(testClass, true);
    m_instanceHashes = IObject.objectHashCodes(testClass);
    m_xmlTest = testClass.getXmlTest();
    m_xmlClass = testClass.getXmlClass();
  }

  /**
   * Replaces the {@code @BeforeMethod} methods.
   *
   * @param beforeTestMethods the new methods.
   */
  public void setBeforeTestMethods(ITestNGMethod[] beforeTestMethods) {
    m_beforeTestMethods = List.of(beforeTestMethods);
  }

  /**
   * Replaces the {@code @AfterMethod} methods.
   *
   * @param afterTestMethods the new methods.
   */
  public void setAfterTestMethod(ITestNGMethod[] afterTestMethods) {
    m_afterTestMethods = List.of(afterTestMethods);
  }

  /** Returns the {@code @AfterClass} methods. */
  @Override
  public ITestNGMethod[] getAfterClassMethods() {
    return m_afterClassMethods.toArray(ITestNGMethod[]::new);
  }

  /** Returns the {@code @AfterMethod} methods. */
  @Override
  public ITestNGMethod[] getAfterTestMethods() {
    return m_afterTestMethods.toArray(ITestNGMethod[]::new);
  }

  /** Returns the {@code @BeforeClass} methods. */
  @Override
  public ITestNGMethod[] getBeforeClassMethods() {
    return m_beforeClassMethods.toArray(ITestNGMethod[]::new);
  }

  /** Returns the {@code @BeforeMethod} methods. */
  @Override
  public ITestNGMethod[] getBeforeTestMethods() {
    return m_beforeTestMethods.toArray(ITestNGMethod[]::new);
  }

  /** Returns the test methods. */
  @Override
  public ITestNGMethod[] getTestMethods() {
    return m_testMethods;
  }

  @Override
  public ITestNGMethod[] getBeforeSuiteMethods() {
    return m_beforeSuiteMethods.toArray(ITestNGMethod[]::new);
  }

  @Override
  public ITestNGMethod[] getAfterSuiteMethods() {
    return m_afterSuiteMethods.toArray(ITestNGMethod[]::new);
  }

  @Override
  public ITestNGMethod[] getBeforeTestConfigurationMethods() {
    return m_beforeTestConfMethods.toArray(ITestNGMethod[]::new);
  }

  @Override
  public ITestNGMethod[] getAfterTestConfigurationMethods() {
    return m_afterTestConfMethods.toArray(ITestNGMethod[]::new);
  }

  /** Returns the {@code @BeforeGroups} methods. */
  @Override
  public ITestNGMethod[] getBeforeGroupsMethods() {
    return m_beforeGroupsMethods;
  }

  /** Returns the {@code @AfterGroups} methods. */
  @Override
  public ITestNGMethod[] getAfterGroupsMethods() {
    return m_afterGroupsMethods.toArray(ITestNGMethod[]::new);
  }

  /** @see org.testng.internal.IObject#getObjectHashCodes() */
  @Override
  public long[] getObjectHashCodes() {
    return m_instanceHashes;
  }

  @Deprecated
  @Override
  public long[] getInstanceHashCodes() {
    return getObjectHashCodes();
  }

  @Deprecated
  @Override
  public Object[] getInstances(boolean reuse) {
    return Arrays.stream(m_instances).map(IdentifiableObject::getInstance).toArray(Object[]::new);
  }

  @Override
  public String getName() {
    return getRealClass().getName();
  }

  @Override
  public Class<?> getRealClass() {
    Class<?> testClass = m_testClass;
    if (testClass == null) {
      throw new IllegalStateException(
          "setTestClass has not been called on " + getClass().getName());
    }
    return testClass;
  }

  @Deprecated
  @Override
  public void addInstance(Object instance) {}

  @Override
  public void addObject(IdentifiableObject instance) {}

  @Override
  public IdentifiableObject[] getObjects(boolean create, @Nullable String errorMsgPrefix) {
    return m_instances;
  }

  /**
   * Sets the class of the test.
   *
   * @param declaringClass the class.
   */
  public void setTestClass(Class<?> declaringClass) {
    m_testClass = declaringClass;
  }

  @Override
  public @Nullable String getTestName() {
    return null;
  }

  @Override
  public @Nullable XmlTest getXmlTest() {
    return m_xmlTest;
  }

  @Override
  public @Nullable XmlClass getXmlClass() {
    return m_xmlClass;
  }
}
