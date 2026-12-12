package test.cli.testpackage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.testng.IAlterSuiteListener;
import org.testng.ITestResult;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.cli.CliParseException;
import org.testng.cli.jcommander.JCommanderCliRunner;
import org.testng.reporters.FailedReporter;
import org.testng.testhelper.OutputDirectoryPatch;
import org.testng.xml.SuiteXmlParser;
import org.testng.xml.XmlClass;
import org.testng.xml.XmlPackage;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;
import test.SimpleBaseTest;
import test.cli.testpackage.b.OtherSample;

/** GITHUB-1226. {@code -testpackages} selects test classes by package, like {@code <package>}. */
public class TestPackageCommandLineTest extends SimpleBaseTest {

  private static final String TEST_PACKAGES = "-testpackages";
  private static final String A = "test.cli.testpackage.a";
  private static final String B = "test.cli.testpackage.b";
  private static final String C = "test.cli.testpackage.c";

  @Test(description = "GITHUB-1226")
  public void runsTheClassesOfThePackageButNotOfItsSubPackages() {
    assertThat(run(TEST_PACKAGES, A)).containsExactly("firstTest");
  }

  @Test(description = "GITHUB-1226")
  public void aTrailingWildcardAlsoRunsTheSubPackages() {
    assertThat(run(TEST_PACKAGES, A + ".*")).containsExactlyInAnyOrder("firstTest", "nestedTest");
  }

  @Test(description = "GITHUB-1226")
  public void acceptsACommaSeparatedListOfPackages() {
    assertThat(run(TEST_PACKAGES, A + "," + B)).containsExactlyInAnyOrder("firstTest", "otherTest");
  }

  @Test(description = "GITHUB-1226")
  public void combinesWithTestClass() {
    assertThat(run(TEST_PACKAGES, A, "-testclass", B + ".OtherSample"))
        .containsExactlyInAnyOrder("firstTest", "otherTest");
  }

  @Test(description = "GITHUB-1226")
  public void aClassThatTestClassPutsInItsOwnTestRunsOnce() {
    assertThat(run(TEST_PACKAGES, C, "-testclass", C + ".NamedSample"))
        .containsExactly("namedTest");
  }

  @Test(description = "GITHUB-1226")
  public void groupsFilterThePackagesWithoutATestClass() {
    assertThat(run(TEST_PACKAGES, A + ".*", "-groups", "nested")).containsExactly("nestedTest");
  }

  @Test(description = "GITHUB-1226")
  public void aPackageListThatNamesNoPackageSelectsNothing() {
    assertThatThrownBy(() -> run(TEST_PACKAGES, " , "))
        .isInstanceOf(CliParseException.class)
        .hasMessageContaining("at least one");
  }

  @Test(description = "GITHUB-1226")
  public void theJavaApiRunsThePackages() {
    TestNG testng = create();
    testng.setTestPackages(Collections.singletonList(new XmlPackage(A + ".*")));
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);

    testng.run();

    assertThat(names(listener.getPassedTests()))
        .containsExactlyInAnyOrder("firstTest", "nestedTest");
  }

  @Test(description = "GITHUB-1226")
  public void theJavaApiKeepsTheSuitesThatWereSetBefore() {
    TestNG testng = create();
    List<XmlSuite> suites = new ArrayList<>();
    suites.add(createXmlSuite("Suite", "Test", OtherSample.class));
    testng.setXmlSuites(suites);
    testng.setTestPackages(Collections.singletonList(new XmlPackage(A)));
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);

    testng.run();

    assertThat(names(listener.getPassedTests()))
        .containsExactlyInAnyOrder("otherTest", "firstTest");
  }

  @Test(description = "GITHUB-1226")
  public void anAlterSuiteListenerCanStillChangeThePackage() {
    TestNG testng = create();
    testng.setTestClasses(new Class[] {test.cli.testpackage.c.NamedSample.class});
    testng.setTestPackages(Collections.singletonList(new XmlPackage(C)));
    testng.addListener(new RetargetPackagesTo(A));
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);

    testng.run();

    assertThat(names(listener.getPassedTests()))
        .containsExactlyInAnyOrder("namedTest", "firstTest");
  }

  @Test(description = "GITHUB-1226")
  public void aClassThatAnAlterSuiteListenerAddsToAnotherTestStillRunsInThePackage() {
    TestNG testng = create();
    testng.setTestPackages(Collections.singletonList(new XmlPackage(A)));
    testng.addListener(new AddTestWithClass(test.cli.testpackage.a.FirstSample.class));
    TestListenerAdapter listener = new TestListenerAdapter();
    testng.addListener(listener);

    testng.run();

    assertThat(names(listener.getPassedTests())).containsExactly("firstTest", "firstTest");
  }

  @DataProvider
  public Object[][] packagePrecedence() {
    return new Object[][] {
      {false, true, false},
      {false, false, false},
      {true, true, false},
      {true, false, false},
      {false, true, true},
      {false, false, true},
      {true, true, true},
      {true, false, true}
    };
  }

  @Test(description = "GITHUB-3624", dataProvider = "packagePrecedence")
  public void overlappingPackagesKeepMethodExclusionsOnRoundTrip(
      boolean wildcardFirst, boolean excludeFirst, boolean suitePackage) throws Exception {
    XmlPackage first = new XmlPackage(wildcardFirst ? A + ".*" : A);
    XmlPackage second = new XmlPackage(wildcardFirst ? A : A + ".*");
    TestNG original = create();
    original.setTestClasses(new Class[] {test.cli.testpackage.a.sub.NestedSample.class});
    original.setTestPackages(
        suitePackage ? Collections.singletonList(second) : Arrays.asList(first, second));
    original.addListener(
        new IAlterSuiteListener() {
          @Override
          public void alter(List<XmlSuite> suites) {
            if (suitePackage) {
              suites.forEach(suite -> suite.setXmlPackages(Collections.singletonList(first)));
            }
            XmlPackage selected = excludeFirst ? first : second;
            selected.getXmlClasses().stream()
                .filter(c -> c.getName().equals(test.cli.testpackage.a.FirstSample.class.getName()))
                .forEach(c -> c.setExcludedMethods(Collections.singletonList("firstTest")));
          }
        });
    String[] expected =
        excludeFirst ? new String[] {"nestedTest"} : new String[] {"firstTest", "nestedTest"};
    assertRoundTrip(original, expected.length, expected);
  }

  @Test(description = "GITHUB-3624")
  public void movedCommandLinePackagesKeepExclusionsOnRoundTrip() throws Exception {
    XmlPackage first = new XmlPackage(A);
    XmlPackage second = new XmlPackage(A + ".*");
    TestNG original = create();
    original.setTestClasses(new Class[] {test.cli.testpackage.a.sub.NestedSample.class});
    original.setTestPackages(Arrays.asList(first, second));
    original.addListener(
        new IAlterSuiteListener() {
          @Override
          public void alter(List<XmlSuite> suites) {
            for (XmlSuite suite : suites) {
              XmlTest test = suite.getTests().get(0);
              suite.setXmlPackages(test.getXmlPackages());
              test.setXmlPackages(Collections.emptyList());
            }
            first.getXmlClasses().stream()
                .filter(c -> c.getName().equals(test.cli.testpackage.a.FirstSample.class.getName()))
                .forEach(c -> c.setExcludedMethods(Collections.singletonList("firstTest")));
          }
        });
    assertRoundTrip(original, 1, "nestedTest");
  }

  @Test(description = "GITHUB-3624")
  public void overlappingCommandLineSelectionSurvivesXmlRoundTrip() throws Exception {
    TestNG original = create();
    original.setDefaultSuiteName("Custom selection suite");
    original.setDefaultTestName("Custom package test");
    original.setTestClasses(new Class[] {test.cli.testpackage.c.NamedSample.class});
    original.setTestPackages(Collections.singletonList(new XmlPackage(C)));
    assertRoundTrip(original, 1);
  }

  @Test(description = "GITHUB-3624")
  public void overlappingPackageKeepsItsOtherSelectedClassesOnRoundTrip() throws Exception {
    TestNG original = create();
    original.setTestClasses(new Class[] {test.cli.testpackage.a.FirstSample.class});
    original.setTestPackages(Collections.singletonList(new XmlPackage(A + ".*")));
    assertRoundTrip(original, 2);
  }

  @Test(description = "GITHUB-3624")
  public void alteredPackageSelectionSurvivesXmlRoundTrip() throws Exception {
    TestNG original = create();
    original.setTestClasses(new Class[] {test.cli.testpackage.c.NamedSample.class});
    original.setTestPackages(Collections.singletonList(new XmlPackage(B)));
    original.addListener(new RetargetPackagesTo(C));
    assertRoundTrip(original, 1);
  }

  @Test(description = "GITHUB-3624")
  public void anIndependentXmlTestKeepsItsIntentionalSecondExecution() throws Exception {
    TestNG original = create();
    original.setTestPackages(Collections.singletonList(new XmlPackage(A)));
    original.addListener(new AddTestWithClass(test.cli.testpackage.a.FirstSample.class));
    assertRoundTrip(original, 2);
  }

  @Test(description = "GITHUB-3624")
  public void failedSuiteRerunSelectsFailuresInsteadOfTheFullCommandLineSuite() throws Exception {
    TestNG original = create();
    Path output = Files.createTempDirectory("testng-3624-failed-");
    original.setOutputDirectory(output.toString());
    original.setTestClasses(
        new Class[] {test.cli.testpackage.c.NamedSample.class, FailingSample.class});
    original.setTestPackages(Collections.singletonList(new XmlPackage(C)));
    original.addListener(new FailedReporter());
    TestListenerAdapter before = new TestListenerAdapter();
    original.addListener(before);
    original.run();

    assertThat(before.getPassedTests()).hasSize(1);
    assertThat(before.getFailedTests()).hasSize(1);
    byte[] failedXml = Files.readAllBytes(output.resolve(FailedReporter.TESTNG_FAILED_XML));
    XmlSuite failed =
        new SuiteXmlParser().parse("testng-failed.xml", new ByteArrayInputStream(failedXml), false);
    assertThat(failed.getTests()).hasSize(1);
    assertThat(failed.getTests().get(0).getXmlPackages()).isEmpty();

    TestNG replay = create();
    replay.setXmlSuites(Collections.singletonList(failed));
    TestListenerAdapter after = new TestListenerAdapter();
    replay.addListener(after);
    replay.run();
    assertThat(after.getFailedTests()).hasSize(1);
    assertThat(after.getPassedTests()).isEmpty();
    assertThat(after.getFailedTests().get(0).getMethod().getMethodName()).isEqualTo("fails");
  }

  private static void assertRoundTrip(TestNG original, int expectedCount, String... expectedMethods)
      throws Exception {
    List<XmlSuite> generated = new ArrayList<>();
    original.addListener(
        new IAlterSuiteListener() {
          @Override
          public void alter(List<XmlSuite> suites) {
            generated.addAll(suites);
          }
        });
    TestListenerAdapter before = new TestListenerAdapter();
    original.addListener(before);
    original.run();

    List<XmlSuite> reparsed = new ArrayList<>();
    for (XmlSuite suite : generated) {
      byte[] xml = suite.toXml().getBytes(StandardCharsets.UTF_8);
      reparsed.add(
          new SuiteXmlParser().parse("generated.xml", new ByteArrayInputStream(xml), false));
    }
    TestNG replay = create();
    replay.setXmlSuites(reparsed);
    TestListenerAdapter after = new TestListenerAdapter();
    replay.addListener(after);
    replay.run();

    assertThat(before.getFailedTests()).isEmpty();
    assertThat(after.getFailedTests()).isEmpty();
    assertThat(before.getPassedTests()).hasSize(expectedCount);
    if (expectedMethods.length > 0) {
      assertThat(names(before.getPassedTests())).containsExactlyInAnyOrder(expectedMethods);
      assertThat(names(after.getPassedTests())).containsExactlyInAnyOrder(expectedMethods);
    }
    assertThat(identities(after.getPassedTests()))
        .containsExactlyInAnyOrderElementsOf(identities(before.getPassedTests()));
  }

  private static List<String> identities(List<ITestResult> results) {
    List<String> identities = new ArrayList<>();
    for (ITestResult result : results) {
      identities.add(
          result.getTestContext().getSuite().getName()
              + "/"
              + result.getTestContext().getName()
              + "/"
              + result.getTestClass().getName()
              + "/"
              + result.getMethod().getMethodName());
    }
    return identities;
  }

  private static List<String> run(String... options) {
    List<String> args =
        new ArrayList<>(
            Arrays.asList("-log", "0", "-d", OutputDirectoryPatch.getOutputDirectory()));
    args.addAll(Arrays.asList(options));
    TestListenerAdapter listener = new TestListenerAdapter();
    new JCommanderCliRunner().run(args.toArray(new String[0]), listener);
    assertThat(listener.getFailedTests()).isEmpty();
    return names(listener.getPassedTests());
  }

  private static List<String> names(List<ITestResult> results) {
    List<String> names = new ArrayList<>();
    for (ITestResult result : results) {
      names.add(result.getMethod().getMethodName());
    }
    return names;
  }

  /** Points every package of the suite at another package, as a suite alteration may. */
  public static class RetargetPackagesTo implements IAlterSuiteListener {

    private final String name;

    public RetargetPackagesTo(String name) {
      this.name = name;
    }

    @Override
    public void alter(List<XmlSuite> suites) {
      for (XmlSuite suite : suites) {
        suite.getTests().stream()
            .flatMap(test -> test.getXmlPackages().stream())
            .forEach((XmlPackage xmlPackage) -> xmlPackage.setName(name));
      }
    }
  }

  /** Adds a test that runs one class to every suite, as a suite alteration may. */
  public static class AddTestWithClass implements IAlterSuiteListener {

    private final Class<?> testClass;

    public AddTestWithClass(Class<?> testClass) {
      this.testClass = testClass;
    }

    @Override
    public void alter(List<XmlSuite> suites) {
      for (XmlSuite suite : suites) {
        XmlTest test = new XmlTest(suite);
        test.setName("Added by " + getClass().getSimpleName());
        test.setXmlClasses(Collections.singletonList(new XmlClass(testClass)));
      }
    }
  }
}
