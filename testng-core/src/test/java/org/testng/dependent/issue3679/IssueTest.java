package org.testng.dependent.issue3679;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import org.testng.IInvokedMethod;
import org.testng.IInvokedMethodListener;
import org.testng.ITestContext;
import org.testng.ITestListener;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.annotations.Test;
import org.testng.dependent.samples.issue3679.ExactAndRegexSample;
import org.testng.dependent.samples.issue3679.ExactTopLevelEligibilitySample;
import org.testng.dependent.samples.issue3679.FactoryRegexSample;
import org.testng.dependent.samples.issue3679.InheritedUpstreamBase;
import org.testng.dependent.samples.issue3679.NestedClassNamedRegexSample;
import org.testng.dependent.samples.issue3679.NestedClassRegexSample;
import org.testng.dependent.samples.issue3679.NestedInheritedExactSample;
import org.testng.dependent.samples.issue3679.NestedInheritedRegexSample;
import org.testng.dependent.samples.issue3679.RegexDependsOnSample;
import org.testng.dependent.samples.issue3679.SelfExclusionRegexSample;
import org.testng.dependent.samples.issue3679.TopLevelPrepSample;
import org.testng.dependent.samples.issue3679.TransitiveRegexSample;
import org.testng.dependent.samples.issue3679.sub.Target;
import org.testng.dependent.samples.issue3679.sub_Target;
import org.testng.internal.MethodHelper;
import test.SimpleBaseTest;

/**
 * GITHUB-3679. Group-filtered dependency closure shares candidate matching with runtime resolution
 * so regular expressions, exact names, nested-class eligibility, inherited methods, self-exclusion,
 * transitive chains, and factory instances select and order the expected methods.
 */
public class IssueTest extends SimpleBaseTest {

  @Test(description = "GITHUB-3679")
  public void regexDependencyNamesItsMethodsWithAndWithoutAGroupFilter() {
    Run filtered = new Run("g", RegexDependsOnSample.class);
    assertThat(filtered.selected)
        .containsExactlyInAnyOrder(
            "RegexDependsOnSample.prepOne",
            "RegexDependsOnSample.prepTwo",
            "RegexDependsOnSample.main");
    assertPassedAndOrder(
        filtered,
        List.of(
            "RegexDependsOnSample.prepOne",
            "RegexDependsOnSample.prepTwo",
            "RegexDependsOnSample.main"),
        "RegexDependsOnSample.prepOne",
        "RegexDependsOnSample.main");
    assertThat(filtered.events)
        .containsSubsequence(
            "start RegexDependsOnSample.prepTwo", "start RegexDependsOnSample.main");

    Run unfiltered = new Run(null, RegexDependsOnSample.class);
    assertThat(unfiltered.selected)
        .containsExactlyInAnyOrder(
            "RegexDependsOnSample.prepOne",
            "RegexDependsOnSample.prepTwo",
            "RegexDependsOnSample.main");
    assertPassedAndOrder(
        unfiltered,
        List.of(
            "RegexDependsOnSample.prepOne",
            "RegexDependsOnSample.prepTwo",
            "RegexDependsOnSample.main"),
        "RegexDependsOnSample.prepOne",
        "RegexDependsOnSample.main");
    assertThat(unfiltered.events)
        .containsSubsequence(
            "start RegexDependsOnSample.prepTwo", "start RegexDependsOnSample.main");
  }

  /**
   * A regular expression without the binary name of another nested class does not match methods of
   * that nested class (GITHUB-141), so a group-filtered run leaves {@code Inner.prep} out.
   */
  @Test(description = "GITHUB-3679")
  public void regexDependencyLeavesOtherNestedClassMethodsOut() {
    Run filtered = new Run("g", NestedClassRegexSample.class, NestedClassRegexSample.Inner.class);
    assertThat(filtered.selected)
        .containsExactlyInAnyOrder("NestedClassRegexSample.helper", "NestedClassRegexSample.main");
    assertPassedAndOrder(
        filtered,
        List.of("NestedClassRegexSample.helper", "NestedClassRegexSample.main"),
        "NestedClassRegexSample.helper",
        "NestedClassRegexSample.main");

    Run unfiltered =
        new Run(null, NestedClassRegexSample.class, NestedClassRegexSample.Inner.class);
    assertThat(unfiltered.selected)
        .containsExactlyInAnyOrder(
            "NestedClassRegexSample.helper", "NestedClassRegexSample.main", "Inner.prep");
    assertPassedAndOrder(
        unfiltered,
        List.of("NestedClassRegexSample.helper", "NestedClassRegexSample.main", "Inner.prep"),
        "NestedClassRegexSample.helper",
        "NestedClassRegexSample.main");
  }

  /**
   * A regular expression that starts with the binary name of another nested class selects only the
   * matching methods of that nested class.
   */
  @Test(description = "GITHUB-3679")
  public void regexDependencyWithNestedClassBinaryNameSelectsOnlyMatchingNestedMethods() {
    Run filtered = new Run("g", NestedClassNamedRegexSample.class);
    assertThat(filtered.selected)
        .containsExactlyInAnyOrder(
            "Inner.prepOne", "Inner.prepTwo", "NestedClassNamedRegexSample.main");
    assertPassedAndOrder(
        filtered,
        List.of("Inner.prepOne", "Inner.prepTwo", "NestedClassNamedRegexSample.main"),
        "Inner.prepOne",
        "NestedClassNamedRegexSample.main");
    assertThat(filtered.events)
        .containsSubsequence("start Inner.prepTwo", "start NestedClassNamedRegexSample.main");

    Run unfiltered = new Run(null, NestedClassNamedRegexSample.class);
    assertThat(unfiltered.selected)
        .containsExactlyInAnyOrder(
            "Inner.prepOne",
            "Inner.prepTwo",
            "Inner.unrelated",
            "NestedClassNamedRegexSample.main");
    assertPassedAndOrder(
        unfiltered,
        List.of(
            "Inner.prepOne",
            "Inner.prepTwo",
            "Inner.unrelated",
            "NestedClassNamedRegexSample.main"),
        "Inner.prepOne",
        "NestedClassNamedRegexSample.main");
    assertThat(unfiltered.events)
        .containsSubsequence("start Inner.prepTwo", "start NestedClassNamedRegexSample.main");
  }

  /**
   * A regular expression naming inherited methods of another nested class matches through the
   * binary name of the nested class and leaves the top-level base class out when filtered.
   */
  @Test(description = "GITHUB-3679")
  public void regexDependencyMatchesInheritedMethodsOnAnotherNestedClass() {
    Run filtered = new Run("g", NestedInheritedRegexSample.class, InheritedUpstreamBase.class);
    assertThat(filtered.selected)
        .containsExactlyInAnyOrder(
            "Upstream.prepOne", "Upstream.prepTwo", "NestedInheritedRegexSample.main");
    assertPassedAndOrder(
        filtered,
        List.of("Upstream.prepOne", "Upstream.prepTwo", "NestedInheritedRegexSample.main"),
        "Upstream.prepOne",
        "NestedInheritedRegexSample.main");
    assertThat(filtered.events)
        .containsSubsequence("start Upstream.prepTwo", "start NestedInheritedRegexSample.main");

    Run unfiltered = new Run(null, NestedInheritedRegexSample.class, InheritedUpstreamBase.class);
    assertThat(unfiltered.selected)
        .containsExactlyInAnyOrder(
            "Upstream.prepOne",
            "Upstream.prepTwo",
            "Upstream.unrelated",
            "InheritedUpstreamBase.prepOne",
            "InheritedUpstreamBase.prepTwo",
            "InheritedUpstreamBase.unrelated",
            "NestedInheritedRegexSample.main");
    assertPassedAndOrder(
        unfiltered,
        List.of(
            "Upstream.prepOne",
            "Upstream.prepTwo",
            "Upstream.unrelated",
            "InheritedUpstreamBase.prepOne",
            "InheritedUpstreamBase.prepTwo",
            "InheritedUpstreamBase.unrelated",
            "NestedInheritedRegexSample.main"),
        "Upstream.prepOne",
        "NestedInheritedRegexSample.main");
    assertThat(unfiltered.events)
        .containsSubsequence("start Upstream.prepTwo", "start NestedInheritedRegexSample.main");
  }

  /**
   * An exact dependency naming one inherited method of another nested class selects only that
   * inherited copy and leaves both siblings and the base class out when filtered.
   */
  @Test(description = "GITHUB-3679")
  public void exactDependencyMatchesInheritedMethodOnAnotherNestedClass() {
    Run filtered = new Run("g", NestedInheritedExactSample.class, InheritedUpstreamBase.class);
    assertThat(filtered.selected)
        .containsExactlyInAnyOrder("Upstream.prepOne", "NestedInheritedExactSample.main");
    assertPassedAndOrder(
        filtered,
        List.of("Upstream.prepOne", "NestedInheritedExactSample.main"),
        "Upstream.prepOne",
        "NestedInheritedExactSample.main");

    Run unfiltered = new Run(null, NestedInheritedExactSample.class, InheritedUpstreamBase.class);
    assertThat(unfiltered.selected)
        .containsExactlyInAnyOrder(
            "Upstream.prepOne",
            "Upstream.prepTwo",
            "Upstream.unrelated",
            "InheritedUpstreamBase.prepOne",
            "InheritedUpstreamBase.prepTwo",
            "InheritedUpstreamBase.unrelated",
            "NestedInheritedExactSample.main");
    assertPassedAndOrder(
        unfiltered,
        List.of(
            "Upstream.prepOne",
            "Upstream.prepTwo",
            "Upstream.unrelated",
            "InheritedUpstreamBase.prepOne",
            "InheritedUpstreamBase.prepTwo",
            "InheritedUpstreamBase.unrelated",
            "NestedInheritedExactSample.main"),
        "Upstream.prepOne",
        "NestedInheritedExactSample.main");
  }

  /**
   * An exact dependency naming a top-level class applies candidate eligibility and keeps an
   * inheriting nested subclass out of a group-filtered run.
   */
  @Test(description = "GITHUB-3679")
  public void exactDependencyForTopLevelClassAppliesCandidateEligibility() {
    Run filtered = new Run("g", ExactTopLevelEligibilitySample.class, TopLevelPrepSample.class);
    assertThat(filtered.selected)
        .containsExactlyInAnyOrder(
            "TopLevelPrepSample.prepare", "ExactTopLevelEligibilitySample.main");
    assertPassedAndOrder(
        filtered,
        List.of("TopLevelPrepSample.prepare", "ExactTopLevelEligibilitySample.main"),
        "TopLevelPrepSample.prepare",
        "ExactTopLevelEligibilitySample.main");

    Run unfiltered = new Run(null, ExactTopLevelEligibilitySample.class, TopLevelPrepSample.class);
    assertThat(unfiltered.selected)
        .containsExactlyInAnyOrder(
            "TopLevelPrepSample.prepare",
            "NestedSubclass.prepare",
            "ExactTopLevelEligibilitySample.main");
    assertThat(names(unfiltered.results.getPassedTests()))
        .containsExactlyInAnyOrder(
            "TopLevelPrepSample.prepare", "ExactTopLevelEligibilitySample.main");
    assertThat(names(unfiltered.results.getFailedTests()))
        .containsExactly("NestedSubclass.prepare");
    assertThat(unfiltered.results.getSkippedTests()).isEmpty();
    assertThat(unfiltered.dependenciesOf("main")).containsExactly("TopLevelPrepSample.prepare");
  }

  /**
   * An exact match does not bypass regular-expression matching, so a dotted value selects every
   * method that runtime matching selects.
   */
  @Test(description = "GITHUB-3679")
  public void exactMatchDoesNotBypassRegexMatching() {
    Run filtered = new Run("g", ExactAndRegexSample.class, Target.class, sub_Target.class);
    assertThat(filtered.selected)
        .containsExactlyInAnyOrder("Target.prep", "sub_Target.prep", "ExactAndRegexSample.main");
    assertThat(filtered.dependenciesOf("main"))
        .containsExactlyInAnyOrder("Target.prep", "sub_Target.prep");
    assertPassedAndOrder(
        filtered,
        List.of("Target.prep", "sub_Target.prep", "ExactAndRegexSample.main"),
        "Target.prep",
        "ExactAndRegexSample.main");

    Run unfiltered = new Run(null, ExactAndRegexSample.class, Target.class, sub_Target.class);
    assertThat(unfiltered.selected)
        .containsExactlyInAnyOrder("Target.prep", "sub_Target.prep", "ExactAndRegexSample.main");
    assertThat(unfiltered.dependenciesOf("main"))
        .containsExactlyInAnyOrder("Target.prep", "sub_Target.prep");
    assertPassedAndOrder(
        unfiltered,
        List.of("Target.prep", "sub_Target.prep", "ExactAndRegexSample.main"),
        "Target.prep",
        "ExactAndRegexSample.main");
  }

  /**
   * Candidate matching excludes the dependent method itself, so a pattern that would match only
   * itself falls back to the test class in a group-filtered run just as it does at run time. The
   * fallback reads the rest of the value as a pattern for the methods of the test class, so it
   * names the inherited {@code mainHelper} and not {@code helper}.
   */
  @Test(description = "GITHUB-3679")
  public void dependencyMatchingExcludesCurrentMethodBeforeFallback() {
    Run filtered = new Run("g", SelfExclusionRegexSample.class);
    assertThat(filtered.selected)
        .containsExactlyInAnyOrder(
            "SelfExclusionRegexSample.mainHelper", "SelfExclusionRegexSample.main");
    assertPassedAndOrder(
        filtered,
        List.of("SelfExclusionRegexSample.mainHelper", "SelfExclusionRegexSample.main"),
        "SelfExclusionRegexSample.mainHelper",
        "SelfExclusionRegexSample.main");

    Run unfiltered = new Run(null, SelfExclusionRegexSample.class);
    assertThat(unfiltered.selected)
        .containsExactlyInAnyOrder(
            "SelfExclusionRegexSample.helper",
            "SelfExclusionRegexSample.mainHelper",
            "SelfExclusionRegexSample.main");
    assertThat(unfiltered.dependenciesOf("main"))
        .containsExactly("SelfExclusionRegexSample.mainHelper");
    assertPassedAndOrder(
        unfiltered,
        List.of(
            "SelfExclusionRegexSample.helper",
            "SelfExclusionRegexSample.mainHelper",
            "SelfExclusionRegexSample.main"),
        "SelfExclusionRegexSample.mainHelper",
        "SelfExclusionRegexSample.main");
  }

  /**
   * Transitive dependencies across regular-expression and exact values pull every upstream method
   * into a group-filtered run while leaving unrelated methods out.
   */
  @Test(description = "GITHUB-3679")
  public void transitiveRegexDependenciesJoinGroupFilteredRunInOrder() {
    Run filtered = new Run("g", TransitiveRegexSample.class);
    assertThat(filtered.selected)
        .containsExactlyInAnyOrder(
            "TransitiveRegexSample.stepA1",
            "TransitiveRegexSample.stepA2",
            "TransitiveRegexSample.stepB1",
            "TransitiveRegexSample.stepB2",
            "TransitiveRegexSample.stepC");
    assertTransitiveOrder(filtered, false);

    Run unfiltered = new Run(null, TransitiveRegexSample.class);
    assertThat(unfiltered.selected)
        .containsExactlyInAnyOrder(
            "TransitiveRegexSample.stepA1",
            "TransitiveRegexSample.stepA2",
            "TransitiveRegexSample.stepB1",
            "TransitiveRegexSample.stepB2",
            "TransitiveRegexSample.stepC",
            "TransitiveRegexSample.unrelated");
    assertTransitiveOrder(unfiltered, true);
  }

  /**
   * Multiple {@code @Factory} instances keep their matched dependencies and per-instance execution
   * order under a group filter, while leaving unrelated methods out.
   */
  @Test(description = "GITHUB-3679")
  public void multipleFactoryInstancesRunRegexDependenciesInOrder() {
    Run filtered = new Run("g", FactoryRegexSample.class);
    assertThat(filtered.selected)
        .containsExactlyInAnyOrder(
            "first:FactoryRegexSample.prepOne",
            "first:FactoryRegexSample.prepTwo",
            "first:FactoryRegexSample.main",
            "second:FactoryRegexSample.prepOne",
            "second:FactoryRegexSample.prepTwo",
            "second:FactoryRegexSample.main");
    assertFactoryOrder(filtered, false);

    Run unfiltered = new Run(null, FactoryRegexSample.class);
    assertThat(unfiltered.selected)
        .containsExactlyInAnyOrder(
            "first:FactoryRegexSample.prepOne",
            "first:FactoryRegexSample.prepTwo",
            "first:FactoryRegexSample.unrelated",
            "first:FactoryRegexSample.main",
            "second:FactoryRegexSample.prepOne",
            "second:FactoryRegexSample.prepTwo",
            "second:FactoryRegexSample.unrelated",
            "second:FactoryRegexSample.main");
    assertFactoryOrder(unfiltered, true);
  }

  private static void assertTransitiveOrder(Run run, boolean includeUnrelated) {
    List<String> expectedPassed =
        new ArrayList<>(
            List.of(
                "TransitiveRegexSample.stepA1",
                "TransitiveRegexSample.stepA2",
                "TransitiveRegexSample.stepB1",
                "TransitiveRegexSample.stepB2",
                "TransitiveRegexSample.stepC"));
    if (includeUnrelated) {
      expectedPassed.add("TransitiveRegexSample.unrelated");
    }
    assertThat(names(run.results.getPassedTests()))
        .containsExactlyInAnyOrderElementsOf(expectedPassed);
    assertThat(run.results.getFailedTests()).isEmpty();
    assertThat(run.results.getSkippedTests()).isEmpty();
    assertThat(run.events)
        .containsSubsequence(
            "start TransitiveRegexSample.stepA1",
            "start TransitiveRegexSample.stepB1",
            "start TransitiveRegexSample.stepC")
        .containsSubsequence(
            "start TransitiveRegexSample.stepA2",
            "start TransitiveRegexSample.stepB1",
            "start TransitiveRegexSample.stepC")
        .containsSubsequence(
            "start TransitiveRegexSample.stepA1",
            "start TransitiveRegexSample.stepB2",
            "start TransitiveRegexSample.stepC");
  }

  private static void assertFactoryOrder(Run run, boolean includeUnrelated) {
    List<String> expectedPassed =
        new ArrayList<>(
            List.of(
                "first:FactoryRegexSample.prepOne",
                "first:FactoryRegexSample.prepTwo",
                "first:FactoryRegexSample.main",
                "second:FactoryRegexSample.prepOne",
                "second:FactoryRegexSample.prepTwo",
                "second:FactoryRegexSample.main"));
    if (includeUnrelated) {
      expectedPassed.add("first:FactoryRegexSample.unrelated");
      expectedPassed.add("second:FactoryRegexSample.unrelated");
    }
    assertThat(names(run.results.getPassedTests()))
        .containsExactlyInAnyOrderElementsOf(expectedPassed);
    assertThat(run.results.getFailedTests()).isEmpty();
    assertThat(run.results.getSkippedTests()).isEmpty();
    assertThat(run.events)
        .containsSubsequence(
            "start first:FactoryRegexSample.prepOne", "start first:FactoryRegexSample.main")
        .containsSubsequence(
            "start first:FactoryRegexSample.prepTwo", "start first:FactoryRegexSample.main")
        .containsSubsequence(
            "start second:FactoryRegexSample.prepOne", "start second:FactoryRegexSample.main")
        .containsSubsequence(
            "start second:FactoryRegexSample.prepTwo", "start second:FactoryRegexSample.main");
  }

  private static void assertPassedAndOrder(
      Run run, List<String> expectedPassed, String before, String after) {
    assertThat(names(run.results.getPassedTests()))
        .containsExactlyInAnyOrderElementsOf(expectedPassed);
    assertThat(run.results.getFailedTests()).isEmpty();
    assertThat(run.results.getSkippedTests()).isEmpty();
    assertThat(run.events).containsSubsequence("start " + before, "start " + after);
  }

  /** Runs the given classes, filtered to the given group when one is given. */
  private static final class Run implements IInvokedMethodListener, ITestListener {

    private final TestListenerAdapter results = new TestListenerAdapter();
    private final List<String> events = Collections.synchronizedList(new ArrayList<>());
    private final List<String> selected = new ArrayList<>();
    private final List<ITestNGMethod> allMethods = new ArrayList<>();

    private Run(String includedGroup, Class<?>... classes) {
      TestNG testng = create(classes);
      if (includedGroup != null) {
        testng.setGroups(includedGroup);
      }
      testng.addListener(results);
      testng.addListener(this);
      testng.run();
    }

    @Override
    public void onStart(ITestContext context) {
      allMethods.addAll(Arrays.asList(context.getAllTestMethods()));
      allMethods.stream().map(IssueTest::name).forEach(selected::add);
    }

    private List<String> dependenciesOf(String methodName) {
      ITestNGMethod target =
          allMethods.stream()
              .filter(m -> m.getMethodName().equals(methodName))
              .findFirst()
              .orElseThrow(AssertionError::new);
      return Arrays.stream(
              MethodHelper.findDependedUponMethods(
                  target, allMethods.toArray(new ITestNGMethod[0])))
          .map(IssueTest::name)
          .collect(Collectors.toList());
    }

    @Override
    public void beforeInvocation(IInvokedMethod method, ITestResult testResult) {
      if (method.isTestMethod()) {
        events.add("start " + name(testResult));
      }
    }
  }

  private static List<String> names(Collection<ITestResult> results) {
    return results.stream().map(IssueTest::name).collect(Collectors.toList());
  }

  private static String name(ITestResult result) {
    return name(result.getMethod());
  }

  private static String name(ITestNGMethod method) {
    Object instance = method.getInstance();
    String prefix =
        instance instanceof FactoryRegexSample ? ((FactoryRegexSample) instance).id() + ":" : "";
    return prefix
        + method.getTestClass().getRealClass().getSimpleName()
        + "."
        + method.getMethodName();
  }
}
