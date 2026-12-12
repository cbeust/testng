package org.testng.internal;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.testng.IDataProviderMethod;
import org.testng.ITestClass;
import org.testng.ITestNGMethod;
import org.testng.ITestObjectFactory;
import org.testng.annotations.CustomAttribute;
import org.testng.annotations.ITestAnnotation;
import org.testng.internal.annotations.AnnotationHelper;
import org.testng.internal.annotations.IAnnotationFinder;
import org.testng.xml.XmlClass;
import org.testng.xml.XmlInclude;
import org.testng.xml.XmlTest;

/**
 * A test method: a method with {@code @Test}, or a public method of a class with {@code @Test}.
 *
 * <p>It reads most of its settings from the {@code @Test} of the method. When the method has no
 * {@code @Test}, it reads them from the {@code @Test} of the class. Three settings are different:
 * the groups, the groups that the method depends on, and the methods that it depends on. The method
 * gets those from both annotations.
 */
public class TestNGMethod extends BaseTestMethod {

  /** Shared for the same reason as {@link BaseTestMethod#EMPTY_STRING_ARRAY}. */
  private static final CustomAttribute[] NO_ATTRIBUTES = new CustomAttribute[0];

  private int m_threadPoolSize = 0;
  private int m_invocationCount = 1;
  private int m_successPercentage = 100;
  private boolean isDataDriven = false;
  private CustomAttribute[] m_attributes = NO_ATTRIBUTES;
  private @Nullable IDataProviderMethod dataProviderMethod = null;

  /**
   * Creates the test method and reads its settings from {@code @Test} and from the {@code <test>}.
   * The {@code <test>} gives the invocation numbers, and the description when {@code @Test} has
   * none.
   *
   * @param objectFactory creates the objects that the method needs, such as its retry analyzer.
   * @param method the test method.
   * @param finder finds the {@code @Test} annotation.
   * @param xmlTest the {@code <test>} that runs the method.
   * @param instance the instance that runs the method, or {@code null} when there is none yet.
   */
  public TestNGMethod(
      ITestObjectFactory objectFactory,
      Method method,
      IAnnotationFinder finder,
      XmlTest xmlTest,
      IObject.@Nullable IdentifiableObject instance) {
    this(objectFactory, method, finder, instance);
    init(xmlTest);
  }

  /**
   * Creates the method without reading {@code @Test} or the {@code <test>}. {@link #clone()} uses
   * it and copies the settings itself.
   */
  private TestNGMethod(
      ITestObjectFactory objectFactory,
      Method method,
      IAnnotationFinder finder,
      IObject.@Nullable IdentifiableObject instance) {
    super(objectFactory, method.getName(), new ConstructorOrMethod(method), finder, instance);
  }

  /** {@inheritDoc} */
  @Override
  public int getInvocationCount() {
    return m_invocationCount;
  }

  /** {@inheritDoc} */
  @Override
  public int getSuccessPercentage() {
    return m_successPercentage;
  }

  /** {@inheritDoc} */
  @Override
  public boolean isTest() {
    return true;
  }

  private void init(XmlTest xmlTest) {
    setXmlTest(xmlTest);
    String className = m_method.getDeclaringClass().getName();
    if (isInstanceInstantiated()) {
      Object obj = getInstance();
      if (obj != null) {
        className = obj.getClass().getName();
      }
    } else {
      // A lazy @Factory has not created the instance yet. Its factory is a constructor, so the
      // class is the real class. Use it, so that TestNG does not create the instance to read it.
      className = getRealClass().getName();
    }
    setInvocationNumbers(xmlTest.getInvocationNumbers(className + "." + m_method.getName()));

    ITestAnnotation testAnnotation =
        AnnotationHelper.findTest(getAnnotationFinder(), m_method.requireMethod());

    if (testAnnotation == null) {
      // Try on the class
      testAnnotation =
          AnnotationHelper.findTest(getAnnotationFinder(), m_method.getDeclaringClass());
    }

    if (null != testAnnotation) {
      setTimeOut(testAnnotation.getTimeOut());
      m_successPercentage = testAnnotation.getSuccessPercentage();
      isDataDriven = doesTestAnnotationHaveADataProvider(testAnnotation);

      setInvocationCount(testAnnotation.getInvocationCount());
      setThreadPoolSize(testAnnotation.getThreadPoolSize());
      setAlwaysRun(testAnnotation.getAlwaysRun());
      setDescription(findDescription(testAnnotation, xmlTest));
      setEnabled(testAnnotation.getEnabled());
      setRetryAnalyzerClass(testAnnotation.getRetryAnalyzerClass());
      setSkipFailedInvocations(testAnnotation.skipFailedInvocations());
      setInvocationTimeOut(testAnnotation.invocationTimeOut());
      setIgnoreMissingDependencies(testAnnotation.ignoreMissingDependencies());
      setPriority(testAnnotation.getPriority());
      m_attributes = testAnnotation.getAttributes();
    }

    // Groups
    initGroups(ITestAnnotation.class);
  }

  private static boolean doesTestAnnotationHaveADataProvider(ITestAnnotation testAnnotation) {
    return !testAnnotation.getDataProvider().trim().isEmpty()
        || testAnnotation.getDataProviderClass() != null;
  }

  private String findDescription(ITestAnnotation testAnnotation, XmlTest xmlTest) {
    String result = testAnnotation.getDescription();
    if (result != null) {
      return result;
    }
    List<XmlClass> classes = xmlTest.getXmlClasses();
    return classes.stream()
        .filter(this::classNameMatcher)
        .flatMap(xmlClass -> xmlClass.getIncludedMethods().stream())
        .filter(this::methodNameMatcher)
        .map(XmlInclude::getDescription)
        .filter(Objects::nonNull)
        .findFirst()
        .orElse("");
  }

  private boolean classNameMatcher(XmlClass xmlClass) {
    return xmlClass.getName().equals(m_method.getDeclaringClass().getName());
  }

  private boolean methodNameMatcher(XmlInclude xmlInclude) {
    return xmlInclude.getName().equals(m_method.getName());
  }

  /** {@inheritDoc} */
  @Override
  public int getThreadPoolSize() {
    return m_threadPoolSize;
  }

  /** Sets the number of threads on which this method should be invoked. */
  @Override
  public void setThreadPoolSize(int threadPoolSize) {
    m_threadPoolSize = threadPoolSize;
  }

  /** Sets the number of invocations for this method. */
  @Override
  public void setInvocationCount(int counter) {
    m_invocationCount = counter;
  }

  /**
   * Copies this method. TestNG runs each invocation of a method with a pool of threads on a copy.
   * When the method has a test class, the copy gets a test class that wraps it, with copies of its
   * {@code @BeforeMethod} and {@code @AfterMethod} methods.
   *
   * <p>The copy gets its own array of the custom attributes; the attributes themselves are shared.
   *
   * @see org.testng.internal.BaseTestMethod#clone()
   */
  @Override
  public BaseTestMethod clone() {
    TestNGMethod clone =
        new TestNGMethod(
            m_objectFactory,
            getConstructorOrMethod().requireMethod(),
            getAnnotationFinder(),
            cloneInstance());
    clone.setXmlTest(getXmlTest());
    clone.setXmlOccurrence(getXmlClass(), getXmlInclude(), getXmlOccurrenceIndex());
    ITestClass tc = getTestClass();
    if (tc != null) {
      // A method that has no test class yet gives the copy no test class.
      // ConfigurationMethod.clone() does the same.
      NoOpTestClass testClass = new NoOpTestClass(tc);
      testClass.setBeforeTestMethods(clone(tc.getBeforeTestMethods()));
      testClass.setAfterTestMethod(clone(tc.getAfterTestMethods()));
      clone.m_testClass = testClass;
    }
    clone.setDate(getDate());
    clone.setGroups(getGroups());
    clone.setGroupsDependedUpon(getGroupsDependedUpon(), Collections.emptyList());
    clone.setMethodsDependedUpon(getMethodsDependedUpon());
    clone.setAlwaysRun(isAlwaysRun());
    clone.m_beforeGroups = getBeforeGroups();
    clone.m_afterGroups = getAfterGroups();
    clone.m_currentInvocationCount = m_currentInvocationCount;
    clone.setMissingGroup(getMissingGroup());
    clone.setThreadPoolSize(getThreadPoolSize());
    clone.setDescription(getDescription());
    clone.setEnabled(getEnabled());
    clone.setParameterInvocationCount(getParameterInvocationCount());
    clone.setInvocationCount(getInvocationCount());
    clone.m_successPercentage = getSuccessPercentage();
    clone.isDataDriven = isDataDriven();
    clone.setTimeOut(getTimeOut());
    clone.setInvocationTimeOut(getInvocationTimeOut());
    clone.setIgnoreMissingDependencies(ignoreMissingDependencies());
    clone.setRetryAnalyzerClass(getRetryAnalyzerClass());
    clone.setSkipFailedInvocations(skipFailedInvocations());
    clone.setInvocationNumbers(getInvocationNumbers());
    clone.setPriority(getPriority());
    // The constructor that made the clone does not read the @Test annotation, so copy them too.
    // getAttributes() returns the array itself, so the copy gets an array of its own.
    clone.m_attributes = getAttributes().clone();

    return clone;
  }

  private static ITestNGMethod[] clone(ITestNGMethod[] sources) {
    return Arrays.stream(sources).map(ITestNGMethod::clone).toArray(ITestNGMethod[]::new);
  }

  @Override
  public boolean isDataDriven() {
    return isDataDriven;
  }

  @Override
  public CustomAttribute[] getAttributes() {
    return m_attributes;
  }

  @Override
  public @Nullable IDataProviderMethod getDataProviderMethod() {
    return dataProviderMethod;
  }

  /**
   * Sets the data provider that gives the parameters of this method.
   *
   * @param dataProviderMethod the data provider, or {@code null} for none.
   */
  public void setDataProviderMethod(@Nullable IDataProviderMethod dataProviderMethod) {
    this.dataProviderMethod = dataProviderMethod;
  }
}
