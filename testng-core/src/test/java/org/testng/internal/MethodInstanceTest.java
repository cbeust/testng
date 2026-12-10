package org.testng.internal;

import static java.util.Objects.requireNonNull;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import org.jspecify.annotations.Nullable;
import org.testng.IClass;
import org.testng.IMethodInstance;
import org.testng.IRetryAnalyzer;
import org.testng.ITestClass;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.xml.XmlClass;
import org.testng.xml.XmlInclude;
import org.testng.xml.XmlTest;

/**
 * Unit tests for {@link MethodInstance}.
 *
 * @author Andreas Kluth
 */
public class MethodInstanceTest {

  /**
   * The comparator that {@code PreserveOrderMethodInterceptor} sorts with follows the rules of
   * {@link Comparator}, also in the cases where the removed {@code MethodInstance.SORT_BY_INDEX}
   * broke them. Each row also gives the order that the comparator sorts the methods in.
   *
   * <p>{@link TestNGMethodStub} is not a {@link BaseTestMethod}, so it carries no tags of its own,
   * and the comparator reads the {@code <class>} tag of its class. {@code
   * org.testng.preserveorder.issue3676.IssueTest} runs the methods that {@code TestClass} schedules
   * with their own tags.
   */
  @Test(description = "GITHUB-3676", dataProvider = "xmlOrders")
  public void byXmlOrderFollowsTheRulesOfComparator(
      String scenario, List<MethodInstance> methods, List<String> expected) {
    Comparator<IMethodInstance> comparator = MethodInstance.byXmlOrder(methods);
    for (MethodInstance a : methods) {
      for (MethodInstance b : methods) {
        int ab = Integer.signum(comparator.compare(a, b));
        assertThat(ab)
            .as("%s and %s in both directions", name(a), name(b))
            .isEqualTo(-Integer.signum(comparator.compare(b, a)));
        for (MethodInstance c : methods) {
          int bc = Integer.signum(comparator.compare(b, c));
          int ac = Integer.signum(comparator.compare(a, c));
          if (ab == 0) {
            assertThat(ac)
                .as("%s equals %s, so both compare the same to %s", name(a), name(b), name(c))
                .isEqualTo(bc);
          }
          if (ab < 0 && bc < 0) {
            assertThat(ac).as("%s < %s < %s", name(a), name(b), name(c)).isEqualTo(-1);
          }
        }
      }
    }
    List<MethodInstance> sorted = new ArrayList<>(methods);
    sorted.sort(comparator);
    assertThat(sorted).extracting(MethodInstanceTest::name).containsExactlyElementsOf(expected);
  }

  @DataProvider(name = "xmlOrders")
  public Object[][] xmlOrders() {
    XmlTestStub test = new XmlTestStub("Test");
    XmlClassStub oneClass = new XmlClassStub("A", 0, "c", "a");
    XmlClassStub withTags = new XmlClassStub("A", 0, "a3", "a1", "a2");
    XmlClassStub withoutTags = new XmlClassStub("B", 0);
    XmlClassStub withPatterns = new XmlClassStub("A", 0, "z", "m.*", "y", "m1");
    XmlClassStub second = new XmlClassStub("A", 1, "a1");
    XmlClassStub first = new XmlClassStub("B", 0);
    XmlTestStub otherTest = new XmlTestStub("Other test");
    XmlTestStub sameName = new XmlTestStub("Test");
    List<String> suiteOrder =
        new ArrayList<>(
            Arrays.asList(
                "aStatistics",
                "bStatistics",
                "cStatistics",
                "aCategorization",
                "bCategorization",
                "cCategorization",
                "dCategorization",
                "eCategorization",
                "fCategorization",
                "aStatus",
                "aChangeTest",
                "bChangeTest",
                "cChangeTest",
                "dChangeTest",
                "eChangeTest",
                "fChangeTest",
                "gChangeTest",
                "eChangeTest",
                "hChangeTest",
                "iChangeTest",
                "aIdentifier",
                "bIdentifier"));
    suiteOrder.addAll(Collections.nCopies(10, "factoryProducedMethod"));
    return new Object[][] {
      {
        "b runs only because of a dependency, so no <include> tag selects it",
        Arrays.asList(
            method(test, oneClass, "a"), method(test, oneClass, "b"), method(test, oneClass, "c")),
        Arrays.asList("c", "a", "b")
      },
      {
        "two classes with the same index stay in two blocks, in the order of their first method",
        Arrays.asList(
            method(test, withTags, "a1"),
            method(test, withoutTags, "b1"),
            method(test, withTags, "a2"),
            method(test, withTags, "a3")),
        Arrays.asList("a3", "a1", "a2", "b1")
      },
      {
        "m1 follows the tag with its name, not the earlier m.* tag, and m2 follows m.*",
        Arrays.asList(
            method(test, withPatterns, "m1"),
            method(test, withPatterns, "m2"),
            method(test, withPatterns, "y"),
            method(test, withPatterns, "z")),
        Arrays.asList("z", "m2", "y", "m1")
      },
      {
        "a class with no <class> tag comes last",
        Arrays.asList(
            method(test, null, "f1"), method(test, second, "a1"), method(test, first, "b1")),
        Arrays.asList("b1", "a1", "f1")
      },
      {
        "the methods of two <test> tags stay in two blocks",
        Arrays.asList(
            method(otherTest, second, "a1"),
            method(test, first, "b1"),
            method(otherTest, first, "b2")),
        Arrays.asList("b2", "a1", "b1")
      },
      {
        "two <test> tags with the same name stay in two blocks",
        Arrays.asList(method(test, second, "a1"), method(sameName, first, "b1")),
        Arrays.asList("a1", "b1")
      },
      {
        "the methods of the classes with no <test> tag are one more block",
        Arrays.asList(
            method(null, null, "f1"), method(test, first, "b1"), method(null, null, "f2")),
        Arrays.asList("f1", "f2", "b1")
      },
      {
        "32 methods of one <test>, of classes with no <include> tag, and of a @Factory",
        suiteWithFactoryMethods(test),
        suiteOrder
      }
    };
  }

  private static MethodInstance method(
      @Nullable XmlTest xmlTest, @Nullable XmlClass xmlClass, String methodName) {
    return new MethodInstance(
        new TestNGMethodStub(methodName, new TestClassStub(xmlTest, xmlClass)));
  }

  private static String name(IMethodInstance method) {
    return method.getMethod().getMethodName();
  }

  /**
   * The methods of a live suite, reduced to the minimum to create the same condition: classes whose
   * methods have no {@code <include>} tag, two methods with the same name, and ten methods that a
   * {@code @Factory} produced. With 32 methods, {@link List#sort(Comparator)} can detect a
   * comparator that breaks the rules of {@link Comparator}.
   */
  private List<MethodInstance> suiteWithFactoryMethods(XmlTest unittests) {
    List<MethodInstance> methods = new ArrayList<>();
    methods.add(buildMethodInstance(unittests, "StateTest", 1, "aCategorization"));
    methods.add(buildMethodInstance(unittests, "StateTest", 1, "bCategorization"));
    methods.add(buildMethodInstance(unittests, "StateTest", 1, "cCategorization"));
    methods.add(buildMethodInstance(unittests, "StateTest", 1, "dCategorization"));
    methods.add(buildMethodInstance(unittests, "StateTest", 1, "eCategorization"));
    methods.add(buildMethodInstance(unittests, "StateTest", 1, "fCategorization"));
    methods.add(buildMethodInstance(unittests, "StatusTest", 2, "aStatus"));
    for (int i = 0; i < 10; i++) {
      methods.add(buildTestNgFactoryMethodInstance(unittests));
    }
    methods.add(buildMethodInstance(unittests, "ChangeTest", 3, "aChangeTest"));
    methods.add(buildMethodInstance(unittests, "ChangeTest", 3, "bChangeTest"));
    methods.add(buildMethodInstance(unittests, "ChangeTest", 3, "cChangeTest"));
    methods.add(buildMethodInstance(unittests, "ChangeTest", 3, "dChangeTest"));
    methods.add(buildMethodInstance(unittests, "ChangeTest", 3, "eChangeTest"));
    methods.add(buildMethodInstance(unittests, "ChangeTest", 3, "fChangeTest"));
    methods.add(buildMethodInstance(unittests, "ChangeTest", 3, "gChangeTest"));
    methods.add(buildMethodInstance(unittests, "ChangeTest", 3, "eChangeTest"));
    methods.add(buildMethodInstance(unittests, "ChangeTest", 3, "hChangeTest"));
    methods.add(buildMethodInstance(unittests, "ChangeTest", 3, "iChangeTest"));
    methods.add(buildMethodInstance(unittests, "IdentifierClassTest", 4, "aIdentifier"));
    methods.add(buildMethodInstance(unittests, "IdentifierClassTest", 4, "bIdentifier"));
    methods.add(buildMethodInstance(unittests, "StatisticsTest", 0, "aStatistics"));
    methods.add(buildMethodInstance(unittests, "StatisticsTest", 0, "bStatistics"));
    methods.add(buildMethodInstance(unittests, "StatisticsTest", 0, "cStatistics"));
    return methods;
  }

  private MethodInstance buildTestNgFactoryMethodInstance(XmlTest xmlTest) {
    // A factory-produced method has no <class> tag of its own, which is the null XmlClass here.
    // It does have a method name, so the stub carries one rather than pretending otherwise.
    TestClassStub testClass = new TestClassStub(xmlTest, null);
    return new MethodInstance(new TestNGMethodStub("factoryProducedMethod", testClass));
  }

  private MethodInstance buildMethodInstance(
      XmlTest xmlTest, String xmlClassName, int xmlClassIndex, String methodName) {
    TestClassStub testClass =
        new TestClassStub(xmlTest, new XmlClassStub(xmlClassName, xmlClassIndex));
    return new MethodInstance(new TestNGMethodStub(methodName, testClass));
  }

  public static class XmlClassStub extends XmlClass {

    private int index;
    private String name;
    private final List<XmlInclude> includes = new ArrayList<>();

    /** The {@code <include>} tags get the names in {@code includeNames}, in that order. */
    public XmlClassStub(String name, int index, String... includeNames) {
      this.name = name;
      this.index = index;
      for (int i = 0; i < includeNames.length; i++) {
        includes.add(new XmlInclude(includeNames[i], i));
      }
    }

    @Override
    public String getName() {
      return name;
    }

    @Override
    public int getIndex() {
      return index;
    }

    @Override
    public List<XmlInclude> getIncludedMethods() {
      return includes;
    }
  }

  public static class XmlTestStub extends XmlTest {

    private String name;

    public XmlTestStub(String name) {
      this.name = name;
    }

    @Override
    public String getName() {
      return name;
    }
  }

  /**
   * A fake, so the {@code @SuppressWarnings} below are the members {@link ITestClass} still
   * declares and deprecates rather than uses of a deprecated API.
   */
  public static class TestClassStub implements ITestClass, IObject {

    private final @Nullable XmlTest xmlTest;
    private final @Nullable XmlClass xmlClass;

    public TestClassStub(@Nullable XmlTest xmlTest, @Nullable XmlClass xmlClass) {
      this.xmlTest = xmlTest;
      this.xmlClass = xmlClass;
    }

    /** {@code TestResult} names the instance from this, so it must not be null. */
    @Override
    public String getName() {
      return xmlClass == null ? "" : xmlClass.getName();
    }

    @Override
    public @Nullable XmlTest getXmlTest() {
      return xmlTest;
    }

    @Override
    public @Nullable XmlClass getXmlClass() {
      return xmlClass;
    }

    @Override
    public @Nullable String getTestName() {
      return null;
    }

    @Override
    public Class<?> getRealClass() {
      return requireNonNull(xmlClass, "a factory-produced stub has no class tag").getSupportClass();
    }

    @SuppressWarnings("deprecation")
    @Override
    public void addInstance(Object instance) {}

    @Override
    public void addObject(IObject.IdentifiableObject instance) {
      // Intentionally left blank
    }

    @SuppressWarnings("deprecation")
    @Override
    public Object[] getInstances(boolean reuse) {
      return new Object[0];
    }

    @Override
    public IObject.IdentifiableObject[] getObjects(
        boolean create, @Nullable String errorMsgPrefix) {
      return new IObject.IdentifiableObject[0];
    }

    @Override
    public long[] getObjectHashCodes() {
      return new long[0];
    }

    @SuppressWarnings("deprecation")
    @Override
    public long[] getInstanceHashCodes() {
      return getObjectHashCodes();
    }

    @Override
    public ITestNGMethod[] getTestMethods() {
      return new ITestNGMethod[0];
    }

    @Override
    public ITestNGMethod[] getBeforeTestMethods() {
      return new ITestNGMethod[0];
    }

    @Override
    public ITestNGMethod[] getAfterTestMethods() {
      return new ITestNGMethod[0];
    }

    @Override
    public ITestNGMethod[] getBeforeClassMethods() {
      return new ITestNGMethod[0];
    }

    @Override
    public ITestNGMethod[] getAfterClassMethods() {
      return new ITestNGMethod[0];
    }

    @Override
    public ITestNGMethod[] getBeforeSuiteMethods() {
      return new ITestNGMethod[0];
    }

    @Override
    public ITestNGMethod[] getAfterSuiteMethods() {
      return new ITestNGMethod[0];
    }

    @Override
    public ITestNGMethod[] getBeforeTestConfigurationMethods() {
      return new ITestNGMethod[0];
    }

    @Override
    public ITestNGMethod[] getAfterTestConfigurationMethods() {
      return new ITestNGMethod[0];
    }

    @Override
    public ITestNGMethod[] getBeforeGroupsMethods() {
      return new ITestNGMethod[0];
    }

    @Override
    public ITestNGMethod[] getAfterGroupsMethods() {
      return new ITestNGMethod[0];
    }
  }

  public static class TestNGMethodStub implements ITestNGMethod {

    private final @Nullable TestClassStub testClassStub;
    private final String methodName;

    public TestNGMethodStub(String methodName, @Nullable TestClassStub testClassStub) {
      this.methodName = methodName;
      this.testClassStub = testClassStub;
    }

    @Override
    public ITestNGMethod clone() {
      return (TestNGMethodStub) this;
    }

    @Override
    public Class<?> getRealClass() {
      throw new UnsupportedOperationException("Pending implementation");
    }

    @Override
    public @Nullable ITestClass getTestClass() {
      return testClassStub;
    }

    @Override
    public void setTestClass(ITestClass cls) {}

    @Override
    public String getMethodName() {
      return methodName;
    }

    @Override
    public @Nullable Object getInstance() {
      return null;
    }

    @Override
    public long[] getInstanceHashCodes() {
      return new long[0];
    }

    @Override
    public String[] getGroups() {
      return new String[0];
    }

    @Override
    public String[] getGroupsDependedUpon() {
      return new String[0];
    }

    @Override
    public @Nullable String getMissingGroup() {
      return null;
    }

    @Override
    public void setMissingGroup(@Nullable String group) {}

    @Override
    public String[] getBeforeGroups() {
      return new String[0];
    }

    @Override
    public String[] getAfterGroups() {
      return new String[0];
    }

    @Override
    public String[] getMethodsDependedUpon() {
      return new String[0];
    }

    @Override
    public void addMethodDependedUpon(String methodName) {}

    @Override
    public boolean isTest() {
      return false;
    }

    @Override
    public boolean isBeforeMethodConfiguration() {
      return false;
    }

    @Override
    public boolean isAfterMethodConfiguration() {
      return false;
    }

    @Override
    public boolean isBeforeClassConfiguration() {
      return false;
    }

    @Override
    public boolean isAfterClassConfiguration() {
      return false;
    }

    @Override
    public boolean isBeforeSuiteConfiguration() {
      return false;
    }

    @Override
    public boolean isAfterSuiteConfiguration() {
      return false;
    }

    @Override
    public boolean isBeforeTestConfiguration() {
      return false;
    }

    @Override
    public boolean isAfterTestConfiguration() {
      return false;
    }

    @Override
    public boolean isBeforeGroupsConfiguration() {
      return false;
    }

    @Override
    public boolean isAfterGroupsConfiguration() {
      return false;
    }

    @Override
    public long getTimeOut() {
      return 0;
    }

    @Override
    public void setTimeOut(long timeOut) {}

    @Override
    public int getInvocationCount() {
      return 0;
    }

    @Override
    public void setInvocationCount(int count) {}

    @Override
    public void setMoreInvocationChecker(Callable<Boolean> moreInvocationChecker) {}

    @Override
    public boolean hasMoreInvocation() {
      return false;
    }

    @Override
    public int getSuccessPercentage() {
      return 0;
    }

    @Override
    public @Nullable String getId() {
      return null;
    }

    @Override
    public void setId(String id) {}

    @Override
    public long getDate() {
      return 0;
    }

    @Override
    public void setDate(long date) {}

    @Override
    public boolean canRunFromClass(IClass testClass) {
      return false;
    }

    @Override
    public boolean isAlwaysRun() {
      return false;
    }

    @Override
    public int getThreadPoolSize() {
      return 0;
    }

    @Override
    public void setThreadPoolSize(int threadPoolSize) {}

    @Override
    public boolean getEnabled() {
      return false;
    }

    @Override
    public @Nullable String getDescription() {
      return null;
    }

    @Override
    public void setDescription(@Nullable String description) {}

    @Override
    public void incrementCurrentInvocationCount() {}

    @Override
    public int getCurrentInvocationCount() {
      return 0;
    }

    @Override
    public void setParameterInvocationCount(int n) {}

    @Override
    public int getParameterInvocationCount() {
      return 0;
    }

    @Override
    public @Nullable IRetryAnalyzer getRetryAnalyzer(ITestResult result) {
      return null;
    }

    @Override
    public Class<? extends IRetryAnalyzer> getRetryAnalyzerClass() {
      throw new UnsupportedOperationException("Pending implementation");
    }

    @Override
    public void setRetryAnalyzerClass(Class<? extends IRetryAnalyzer> clazz) {}

    @Override
    public boolean skipFailedInvocations() {
      return false;
    }

    @Override
    public void setSkipFailedInvocations(boolean skip) {}

    @Override
    public long getInvocationTimeOut() {
      return 0;
    }

    @Override
    public boolean ignoreMissingDependencies() {
      return false;
    }

    @Override
    public void setIgnoreMissingDependencies(boolean ignore) {}

    @Override
    public List<Integer> getInvocationNumbers() {
      return Collections.emptyList();
    }

    @Override
    public void setInvocationNumbers(List<Integer> numbers) {}

    @Override
    public void addFailedInvocationNumber(int number) {}

    @Override
    public List<Integer> getFailedInvocationNumbers() {
      return Collections.emptyList();
    }

    @Override
    public int getPriority() {
      return 0;
    }

    @Override
    public void setPriority(int priority) {}

    @Override
    public int getInterceptedPriority() {
      return 0;
    }

    @Override
    public void setInterceptedPriority(int priority) {}

    @Override
    public @Nullable XmlTest getXmlTest() {
      return null;
    }

    @Override
    public ConstructorOrMethod getConstructorOrMethod() {
      throw new UnsupportedOperationException("Pending implementation");
    }

    @Override
    public Map<String, String> findMethodParameters(XmlTest test) {
      return Collections.emptyMap();
    }

    @Override
    public String getQualifiedName() {
      return getRealClass().getName() + "." + getMethodName();
    }
  }
}
