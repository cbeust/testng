package org.testng.dependent;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;
import org.testng.ITestContext;
import org.testng.ITestListener;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.annotations.Test;
import org.testng.dependent.samples.pattern.DependsOnOtherClassSample;
import org.testng.dependent.samples.pattern.InheritedPatternSample;
import org.testng.dependent.samples.pattern.InheritedThroughTestClassSample;
import org.testng.dependent.samples.pattern.NestedOverrideOwner;
import org.testng.dependent.samples.pattern.OtherSetupSample;
import org.testng.dependent.samples.pattern.PatternOverrideSample;
import org.testng.dependent.samples.pattern.PatternSample;
import org.testng.dependent.samples.pattern.PatternWithDependantSample;
import org.testng.internal.MethodHelper;
import test.SimpleBaseTest;

/**
 * A {@code dependsOnMethods} value that names no method directly is tried again with the name of
 * the test class in place of its class part (GITHUB-949). The class part is not always everything
 * before the last dot: a pattern such as {@code init.*} has none, a pattern can follow the name of
 * a superclass, and the name of a nested class has a {@code $}. The retry names each method by the
 * test class, so it also finds the methods that the test class inherits. It does not for a value
 * that names another class: an inherited method of the same name must not take the place of the
 * method of that class.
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

  /** Runs the classes, and records the results and the test methods of the run. */
  private static final class Run implements ITestListener {

    private final TestListenerAdapter results = new TestListenerAdapter();
    private final List<ITestNGMethod> allMethods = new ArrayList<>();

    private Run(Class<?>... classes) {
      TestNG testng = create(classes);
      testng.addListener(results);
      testng.addListener(this);
      testng.run();
    }

    @Override
    public void onStart(ITestContext context) {
      allMethods.addAll(Arrays.asList(context.getAllTestMethods()));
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
