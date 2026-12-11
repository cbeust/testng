package org.testng.dependent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import org.testng.IAnnotationTransformer;
import org.testng.IInvokedMethod;
import org.testng.IInvokedMethodListener;
import org.testng.ITestClass;
import org.testng.ITestContext;
import org.testng.ITestListener;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.TestNGException;
import org.testng.annotations.DataProvider;
import org.testng.annotations.ITestAnnotation;
import org.testng.annotations.Test;
import org.testng.dependent.samples.pattern.ConfigurationPatternSample;
import org.testng.dependent.samples.pattern.DependsOnOtherClassSample;
import org.testng.dependent.samples.pattern.InheritedPatternSample;
import org.testng.dependent.samples.pattern.InheritedThroughTestClassSample;
import org.testng.dependent.samples.pattern.NestedOverrideOwner;
import org.testng.dependent.samples.pattern.OtherSetupSample;
import org.testng.dependent.samples.pattern.PatternOverrideSample;
import org.testng.dependent.samples.pattern.PatternSample;
import org.testng.dependent.samples.pattern.PatternWithDependantSample;
import org.testng.dependent.samples.pattern.RegexFormsBase;
import org.testng.dependent.samples.pattern.RegexFormsSample;
import org.testng.dependent.samples.pattern.RegexOtherSample;
import org.testng.internal.MethodHelper;
import test.SimpleBaseTest;

/**
 * A {@code dependsOnMethods} value with a dot that names no method as written is tried again on the
 * test class (GITHUB-949). When the value starts with the name of the test class or of a
 * superclass, the rest is a pattern for the methods of the test class, inherited ones included. A
 * value made of Java identifiers joined by dots names the method with its last name that the test
 * class declares, as before: a method that the test class inherits must not take the place of the
 * method of another class. Any other value, or one that names no method that way, is a pattern for
 * the methods of the test class, such as {@code init.*} or {@code init.[12]}. A run filtered by
 * groups adds the methods that a value names through the same matcher (GITHUB-3679), so each value
 * is checked with and without a group filter. The value of a configuration method goes through the
 * same matcher, among the configuration methods of the same kind.
 */
public class DependsOnMethodsPatternTest extends SimpleBaseTest {

  @Test
  public void patternWithADotNamesOnlyTheMethodsThatItMatches() {
    Run run = new Run(PatternSample.class);
    assertThat(run.dependenciesOf("run"))
        .containsExactlyInAnyOrder("PatternSample.init1", "PatternSample.init2");
    assertThat(names(run.results.getPassedTests()))
        .containsExactlyInAnyOrder(
            "PatternSample.init1", "PatternSample.init2", "PatternSample.run");
    assertThat(names(run.results.getFailedTests())).containsExactly("PatternSample.unrelated");
    assertThat(run.results.getSkippedTests()).isEmpty();
  }

  @Test
  public void patternNamesTheMethodsThatTheTestClassInherits() {
    Run run = new Run(InheritedPatternSample.class);
    assertThat(run.dependenciesOf("run"))
        .containsExactlyInAnyOrder("InheritedPatternSample.init1", "InheritedPatternSample.init2");
    assertThat(names(run.results.getPassedTests()))
        .containsExactlyInAnyOrder(
            "InheritedPatternSample.init1",
            "InheritedPatternSample.init2",
            "InheritedPatternSample.run");
    assertThat(names(run.results.getFailedTests()))
        .containsExactly("InheritedPatternSample.unrelated");
    assertThat(run.results.getSkippedTests()).isEmpty();
  }

  @Test
  public void valueForTheTestClassNamesAMethodThatItInherits() {
    Run run = new Run(InheritedThroughTestClassSample.class);
    assertThat(run.dependenciesOf("run")).containsExactly("InheritedThroughTestClassSample.init1");
    assertThat(names(run.results.getPassedTests()))
        .containsExactlyInAnyOrder(
            "InheritedThroughTestClassSample.init1",
            "InheritedThroughTestClassSample.init2",
            "InheritedThroughTestClassSample.run");
  }

  @Test
  public void methodThatDependsOnAPatternCanHaveDependants() {
    Run run = new Run(PatternWithDependantSample.class);
    assertThat(run.dependenciesOf("run")).containsExactly("PatternWithDependantSample.init");
    assertThat(names(run.results.getPassedTests()))
        .containsExactly(
            "PatternWithDependantSample.init",
            "PatternWithDependantSample.run",
            "PatternWithDependantSample.after");
  }

  @Test
  public void patternAfterTheNameOfASuperclassNamesTheOverride() {
    Run run = new Run(PatternOverrideSample.class);
    assertThat(run.dependenciesOf("afterPrepare")).containsExactly("PatternOverrideSample.prepare");
    assertThat(names(run.results.getPassedTests()))
        .containsExactlyInAnyOrder(
            "PatternOverrideSample.prepare", "PatternOverrideSample.afterPrepare");
    assertThat(names(run.results.getFailedTests()))
        .containsExactly("PatternOverrideSample.unrelated");
    assertThat(run.results.getSkippedTests()).isEmpty();
  }

  @Test
  public void valueForAnotherClassDoesNotNameAMethodThatTheTestClassInherits() {
    Run run = new Run(DependsOnOtherClassSample.class, OtherSetupSample.class);
    assertThat(run.dependenciesOf("run")).containsExactly("OtherSetupSample.setup");
    assertThat(names(run.results.getPassedTests()))
        .containsExactly(
            "OtherSetupSample.setup",
            "DependsOnOtherClassSample.run",
            "DependsOnOtherClassSample.setup");
  }

  @Test
  public void valueForANestedSuperclassNamesTheOverrideOfTheNestedSubclass() {
    Run run = new Run(NestedOverrideOwner.Child.class);
    assertThat(run.dependenciesOf("afterPrepare")).containsExactly("Child.prepare");
    assertThat(run.results.getPassedTests()).isEmpty();
    assertThat(names(run.results.getFailedTests())).containsExactly("Child.prepare");
    assertThat(names(run.results.getSkippedTests())).containsExactly("Child.afterPrepare");
  }

  @DataProvider
  public static Object[][] valuesAndTheMethodsThatTheyName() {
    String sample = RegexFormsSample.class.getName();
    return new Object[][] {
      {
        "init.*",
        List.of(
            "RegexFormsSample.initBase1",
            "RegexFormsSample.init01",
            "RegexFormsSample.init02",
            "RegexFormsSample.init03",
            "RegexFormsSample.init_One",
            "RegexFormsSample.init_Two")
      },
      {"init.[12]", List.of("RegexFormsSample.init01", "RegexFormsSample.init02")},
      {"init.(One|Two)", List.of("RegexFormsSample.init_One", "RegexFormsSample.init_Two")},
      {
        "init.\\d",
        List.of("RegexFormsSample.init01", "RegexFormsSample.init02", "RegexFormsSample.init03")
      },
      {"(init01|init.[12])", List.of("RegexFormsSample.init01", "RegexFormsSample.init02")},
      {"init01|init.[12]", List.of("RegexFormsSample.init01", "RegexFormsSample.init02")},
      // No method is named Two, so the value is a pattern.
      {"init.Two", List.of("RegexFormsSample.init_Two")},
      {sample + ".init.[12]", List.of("RegexFormsSample.init01", "RegexFormsSample.init02")},
      {
        sample + ".init.(One|Two)",
        List.of("RegexFormsSample.init_One", "RegexFormsSample.init_Two")
      },
      {RegexFormsBase.class.getName() + ".init.*", List.of("RegexFormsSample.initBase1")},
      {
        RegexFormsBase.class.getName() + ".init01|init.[12]",
        List.of("RegexFormsSample.init01", "RegexFormsSample.init02")
      },
      {
        RegexOtherSample.class.getName() + ".init.*",
        List.of("RegexOtherSample.init01", "RegexOtherSample.init02")
      },
      // A class name and a method name: the method of the test class with that name (GITHUB-949).
      {"com.example.Elsewhere.other", List.of("RegexFormsSample.other")},
    };
  }

  @Test(dataProvider = "valuesAndTheMethodsThatTheyName")
  public void valueNamesTheSameMethodsWithAndWithoutAGroupFilter(String value, List<String> named) {
    Run unfiltered = new Run(null, value, RegexFormsSample.class, RegexOtherSample.class);
    assertThat(unfiltered.dependenciesOf("follower")).containsExactlyInAnyOrderElementsOf(named);
    assertThat(unfiltered.results.getFailedTests()).isEmpty();
    assertThat(unfiltered.results.getSkippedTests()).isEmpty();
    for (String method : named) {
      assertThat(unfiltered.started).containsSubsequence(method, "RegexFormsSample.follower");
    }

    Run filtered = new Run("follower", value, RegexFormsSample.class, RegexOtherSample.class);
    List<String> expectedRun = new ArrayList<>(named);
    expectedRun.add("RegexFormsSample.follower");
    assertThat(names(filtered.results.getPassedTests()))
        .containsExactlyInAnyOrderElementsOf(expectedRun);
    assertThat(filtered.results.getFailedTests()).isEmpty();
    assertThat(filtered.results.getSkippedTests()).isEmpty();
    assertThat(filtered.started).hasSameSizeAs(expectedRun).endsWith("RegexFormsSample.follower");
  }

  @Test
  public void patternThatMatchesNoMethodIsANonexistentMethod() {
    for (String group : Arrays.asList(null, "follower")) {
      assertThatThrownBy(
              () -> new Run(group, "nothing.*", RegexFormsSample.class, RegexOtherSample.class))
          .isInstanceOf(TestNGException.class)
          .hasMessageContaining("follower() depends on nonexistent method nothing.*");
    }
  }

  @Test
  public void patternOfAConfigurationMethodNamesOnlyTheConfigurationMethodsThatItMatches() {
    Run run = new Run(ConfigurationPatternSample.class);
    assertThat(run.configurationDependenciesOf("setup"))
        .containsExactlyInAnyOrder(
            "ConfigurationPatternSample.init1", "ConfigurationPatternSample.init2");
    assertThat(run.configurationDependenciesOf("baseSetup"))
        .containsExactly("ConfigurationPatternSample.init1");
    assertThat(run.configurationDependenciesOf("teardown"))
        .containsExactlyInAnyOrder(
            "ConfigurationPatternSample.done1", "ConfigurationPatternSample.done2");
    assertThat(run.configurationsStarted)
        .containsSubsequence("ConfigurationPatternSample.init1", "ConfigurationPatternSample.setup")
        .containsSubsequence("ConfigurationPatternSample.init2", "ConfigurationPatternSample.setup")
        .containsSubsequence(
            "ConfigurationPatternSample.done1", "ConfigurationPatternSample.teardown")
        .containsSubsequence(
            "ConfigurationPatternSample.done2", "ConfigurationPatternSample.teardown");
    assertThat(names(run.results.getConfigurationFailures()))
        .containsExactly("ConfigurationPatternSample.unrelatedCleanup");
    assertThat(run.results.getConfigurationSkips()).isEmpty();
    assertThat(names(run.results.getPassedTests()))
        .containsExactly("ConfigurationPatternSample.run");
  }

  /** Runs the classes, and records the results and the test methods of the run. */
  private static final class Run implements ITestListener, IInvokedMethodListener {

    private final TestListenerAdapter results = new TestListenerAdapter();
    private final List<ITestNGMethod> allMethods = new ArrayList<>();
    private final List<String> started = Collections.synchronizedList(new ArrayList<>());
    private final List<String> configurationsStarted =
        Collections.synchronizedList(new ArrayList<>());

    private Run(Class<?>... classes) {
      this(null, null, classes);
    }

    /**
     * Runs the classes, with only the methods of {@code group} and what they depend on when {@code
     * group} is not {@code null}. When {@code followerDependsOn} is not {@code null}, it is the
     * {@code dependsOnMethods} value of {@code RegexFormsSample.follower}.
     */
    private Run(String group, String followerDependsOn, Class<?>... classes) {
      TestNG testng = create(classes);
      if (group != null) {
        testng.setGroups(group);
      }
      if (followerDependsOn != null) {
        testng.addListener(new FollowerDependsOn(followerDependsOn));
      }
      testng.addListener(results);
      testng.addListener(this);
      testng.run();
    }

    @Override
    public void onStart(ITestContext context) {
      allMethods.addAll(Arrays.asList(context.getAllTestMethods()));
    }

    @Override
    public void beforeInvocation(IInvokedMethod method, ITestResult testResult) {
      if (method.isTestMethod()) {
        started.add(name(testResult.getMethod()));
      } else {
        configurationsStarted.add(name(testResult.getMethod()));
      }
    }

    /** The methods that the dependsOnMethods value of the test method names. */
    private List<String> dependenciesOf(String methodName) {
      ITestNGMethod method =
          allMethods.stream()
              .filter(m -> m.getMethodName().equals(methodName))
              .findFirst()
              .orElseThrow(AssertionError::new);
      ITestNGMethod[] upstream =
          MethodHelper.findDependedUponMethods(method, allMethods.toArray(new ITestNGMethod[0]));
      return Arrays.stream(upstream)
          .map(DependsOnMethodsPatternTest::name)
          .collect(Collectors.toList());
    }

    /**
     * The methods that the dependsOnMethods value of a {@code @BeforeMethod} or
     * {@code @AfterMethod} method of the test class names, among the configuration methods of the
     * same kind.
     */
    private List<String> configurationDependenciesOf(String methodName) {
      ITestClass testClass = allMethods.get(0).getTestClass();
      for (ITestNGMethod[] sameKind :
          Arrays.asList(testClass.getBeforeTestMethods(), testClass.getAfterTestMethods())) {
        for (ITestNGMethod method : sameKind) {
          if (method.getMethodName().equals(methodName)) {
            return Arrays.stream(MethodHelper.findDependedUponMethods(method, sameKind))
                .map(DependsOnMethodsPatternTest::name)
                .collect(Collectors.toList());
          }
        }
      }
      throw new AssertionError("No @BeforeMethod or @AfterMethod method named " + methodName);
    }
  }

  /** Sets the {@code dependsOnMethods} value of {@code RegexFormsSample.follower}. */
  private static final class FollowerDependsOn implements IAnnotationTransformer {

    private final String value;

    private FollowerDependsOn(String value) {
      this.value = value;
    }

    @Override
    public void transform(
        ITestAnnotation annotation,
        Class testClass,
        Constructor testConstructor,
        Method testMethod) {
      if (testMethod != null && "follower".equals(testMethod.getName())) {
        annotation.setDependsOnMethods(new String[] {value});
      }
    }
  }

  private static List<String> names(Collection<ITestResult> results) {
    return results.stream()
        .map(ITestResult::getMethod)
        .map(DependsOnMethodsPatternTest::name)
        .collect(Collectors.toList());
  }

  private static String name(ITestNGMethod method) {
    return method.getTestClass().getRealClass().getSimpleName() + "." + method.getMethodName();
  }
}
