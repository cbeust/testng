package test.failedreporter;

import static java.lang.String.format;
import static java.lang.String.join;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import org.testng.internal.thread.ThreadTimeoutException;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;
import org.testng.xml.internal.Parser;
import test.SimpleBaseTest;
import test.failedreporter.dependencies.XmlGroupDependencySample;
import test.failedreporter.issue1297.depend.PassDependsOnFailureSample;
import test.failedreporter.issue1297.depend_on_group.GroupDependFailureSample;
import test.failedreporter.issue1297.depend_on_group.GroupDependPassSample;
import test.failedreporter.issue1297.depend_on_test.PassDependsOnPassSample;
import test.failedreporter.issue1297.groups.GroupsPassSample;
import test.failedreporter.issue1297.groups.GroupsSampleBase;
import test.failedreporter.issue1297.inheritance.InheritanceFailureSample;
import test.failedreporter.issue1297.inheritance.InheritancePassSample;
import test.failedreporter.issue1297.straightforward.AllPassSample;
import test.failedreporter.issue1297.straightforward.FailureSample;
import test.failedreporter.issue2940.DependsOnGroupsDataProviderSample;
import test.failedreporter.issue2940.DependsOnGroupsNestedClosureSample;
import test.failedreporter.issue2940.DependsOnGroupsPassedMemberSample;
import test.failedreporter.timeout.TestTimeOutSample;

public class FailedReporterTest extends SimpleBaseTest {
  public static final String DEPENDENCY_GROUP = "failed";
  public static final String DEPENDENT_GROUP = "run";
  private File mTempDirectory;

  @BeforeMethod
  public void setUp() {
    mTempDirectory = createDirInTempDir("testng-tmp-" + System.currentTimeMillis() % 1000);
  }

  @AfterMethod
  public void tearDown() {
    deleteDir(mTempDirectory);
  }

  @Test
  public void failedAndSkippedMethodsShouldBeIncluded() {
    testFailedReporter(
        new String[] {"f1", "f2"}, "<include name=\"%s\"/>", FailedReporterSampleTest.class);
  }

  @Test
  public void failedMethodWithDataProviderShouldHaveInvocationNumbers() {
    testFailedReporter(
        new String[] {"f1"},
        "<include name=\"%s\" invocation-numbers=\"1\"/>",
        FailedReporter2SampleTest.class);
  }

  @Test(description = "github-1297")
  public void testExclusionOfPassedConfigs() {
    triggerTest(AllPassSample.class, FailureSample.class);
    String[] substitutions = new String[] {AllPassSample.class.getName()};
    runAssertions(mTempDirectory, substitutions, "<class name=\"%s\">", 0);
    substitutions =
        new String[] {"newTest2", "beforeClassFailureSample", "afterClassFailureSample"};
    runAssertions(mTempDirectory, substitutions, "<include name=\"%s\"/>", 1);
  }

  @Test(description = "github-1297")
  public void testExclusionOfPassedConfigsAmidstInheritance() {
    triggerTest(InheritanceFailureSample.class, InheritancePassSample.class);
    String[] substitutions = new String[] {InheritancePassSample.class.getName()};
    runAssertions(mTempDirectory, substitutions, "<class name=\"%s\">", 0);
    substitutions =
        new String[] {
          "newTest2", "baseBeforeTest", "baseAfterClass", "baseBeforeClass", "baseBeforeMethod"
        };
    runAssertions(mTempDirectory, substitutions, "<include name=\"%s\"/>", 1);
  }

  @Test(description = "github-1297")
  public void testExclusionOfPassedConfigsAmidstInheritanceIndependentOfOrder() {
    triggerTest(InheritancePassSample.class, InheritanceFailureSample.class);
    String[] substitutions = new String[] {InheritancePassSample.class.getName()};
    runAssertions(mTempDirectory, substitutions, "<class name=\"%s\">", 0);
    substitutions =
        new String[] {
          "newTest2", "baseBeforeTest", "baseAfterClass", "baseBeforeClass", "baseBeforeMethod"
        };
    runAssertions(mTempDirectory, substitutions, "<include name=\"%s\"/>", 1);
  }

  @Test(description = "github-1297")
  public void testExclusionOfPassedConfigsInvolvingGroupsAtTestLevel() {
    triggerTest(GroupsSampleBase.class.getPackage().getName(), true, DEPENDENT_GROUP);
    String[] substitutions =
        new String[] {GroupsPassSample.class.getName(), GroupsSampleBase.class.getName()};
    runAssertions(mTempDirectory, substitutions, "<class name=\"%s\">", 0);
    substitutions = new String[] {"baseBeforeTest", "baseBeforeClassAlwaysRun", "newTest2"};
    runAssertions(mTempDirectory, substitutions, "<include name=\"%s\"/>", 1);
  }

  @Test(description = "github-1297")
  public void testExclusionOfPassedConfigsInvolvingGroupsAtSuiteLevel() {
    triggerTest(GroupsSampleBase.class.getPackage().getName(), false, DEPENDENT_GROUP);
    String[] substitutions =
        new String[] {GroupsPassSample.class.getName(), GroupsSampleBase.class.getName()};
    runAssertions(mTempDirectory, substitutions, "<class name=\"%s\">", 0);
    substitutions = new String[] {"baseBeforeTest", "baseBeforeClassAlwaysRun", "newTest2"};
    runAssertions(mTempDirectory, substitutions, "<include name=\"%s\"/>", 1);
  }

  @Test(description = "github-1297")
  public void testInclusionOfPassedTestsDependOnFailedPackageSuite() {
    triggerTest(PassDependsOnFailureSample.class.getPackage().getName());
    String[] substitutions = new String[] {PassDependsOnFailureSample.class.getName()};
    runAssertions(mTempDirectory, substitutions, "<class name=\"%s\">", 1);
    substitutions = new String[] {"newTest1", "newTest2"};
    runAssertions(mTempDirectory, substitutions, "<include name=\"%s\"/>", 1);
  }

  @Test(description = "github-1297")
  public void testExclusionOfPassedTestsDependOnPassedTest() {
    triggerTest(PassDependsOnPassSample.class);
    String[] substitutions = new String[] {PassDependsOnPassSample.class.getName()};
    runAssertions(mTempDirectory, substitutions, "<class name=\"%s\">", 1);
    substitutions = new String[] {"test1", "test2", "dependsOnTest2"};
    runAssertions(mTempDirectory, substitutions, "<include name=\"%s\"/>", 1);
    substitutions = new String[] {"dependsOnTest1"};
    runAssertions(mTempDirectory, substitutions, "<include name=\"%s\"/>", 0);
  }

  @Test(description = "github-1297")
  public void testInclusionOfPassedTestsDependOnFailedClassSuite() {
    triggerTest(PassDependsOnFailureSample.class);
    String[] substitutions = new String[] {PassDependsOnFailureSample.class.getName()};
    runAssertions(mTempDirectory, substitutions, "<class name=\"%s\">", 1);
    substitutions = new String[] {"newTest1", "newTest2"};
    runAssertions(mTempDirectory, substitutions, "<include name=\"%s\"/>", 1);
  }

  @Test(description = "github-2940")
  public void testInclusionOfPassedGroupMembersForSkippedDependsOnGroups() {
    triggerTest(DependsOnGroupsPassedMemberSample.class);
    String[] substitutions = new String[] {DependsOnGroupsPassedMemberSample.class.getName()};
    runAssertions(mTempDirectory, substitutions, "<class name=\"%s\">", 1);
    substitutions = new String[] {"passedMember", "failedMember", "skippedDependent"};
    runAssertions(mTempDirectory, substitutions, "<include name=\"%s\"/>", 1);
  }

  @Test(description = "github-2940")
  public void testRerunOfDataProviderDependsOnGroups() {
    DependsOnGroupsDataProviderSample.remainingFailures.set(1);
    triggerTest(DependsOnGroupsDataProviderSample.class);
    String[] substitutions = new String[] {DependsOnGroupsDataProviderSample.class.getName()};
    runAssertions(mTempDirectory, substitutions, "<class name=\"%s\">", 1);
    substitutions = new String[] {"test1", "test2", "test3"};
    runAssertions(mTempDirectory, substitutions, "<include name=\"%s\"/>", 1);

    TestListenerAdapter tla = rerunFailedXml();
    assertTestResultsEqual(tla.getPassedTests(), Arrays.asList("test1", "test2", "test3"));
    assertThat(tla.getFailedTests()).isEmpty();
    assertThat(tla.getSkippedTests()).isEmpty();
  }

  @Test(description = "github-2940")
  public void testRerunOfNestedGroupMemberDependencies() {
    DependsOnGroupsNestedClosureSample.remainingFailures.set(1);
    triggerTest(DependsOnGroupsNestedClosureSample.class);
    String[] substitutions = new String[] {DependsOnGroupsNestedClosureSample.class.getName()};
    runAssertions(mTempDirectory, substitutions, "<class name=\"%s\">", 1);
    substitutions =
        new String[] {"baseSetup", "setup", "passedMember", "failedMember", "skippedDependent"};
    runAssertions(mTempDirectory, substitutions, "<include name=\"%s\"/>", 1);

    TestListenerAdapter tla = rerunFailedXml();
    assertTestResultsEqual(
        tla.getPassedTests(),
        Arrays.asList("baseSetup", "setup", "passedMember", "failedMember", "skippedDependent"));
    assertThat(tla.getFailedTests()).isEmpty();
    assertThat(tla.getSkippedTests()).isEmpty();
  }

  @Test
  public void testRerunOfATimedOutMethodKeepsTheTimeOutOfItsTest() {
    XmlSuite suite = createXmlSuite("timeout_suite");
    XmlTest xmlTest = createXmlTest(suite, "timeout_test", TestTimeOutSample.class);
    xmlTest.setTimeOut(200);
    TestNG tng = create(mTempDirectory.toPath(), suite);
    tng.setUseDefaultListeners(true);
    tng.run();
    runAssertions(mTempDirectory, new String[] {"200"}, "time-out=\"%s\"");

    TestListenerAdapter tla = rerunFailedXml();
    assertTestResultsEqual(tla.getFailedTests(), Collections.singletonList("slow"));
    assertThat(tla.getFailedTests().get(0).getThrowable())
        .isInstanceOf(ThreadTimeoutException.class);
    assertThat(tla.getPassedTests()).isEmpty();
  }

  @Test
  public void testRerunOfAMethodKeepsTheGroupDependenciesOfItsTest() throws IOException {
    XmlSuite suite = createXmlSuite("dependencies_suite");
    XmlTest xmlTest = createXmlTest(suite, "dependencies_test", XmlGroupDependencySample.class);
    xmlTest.addXmlDependencyGroup("run", "setup");
    TestNG tng = create(mTempDirectory.toPath(), suite);
    tng.setUseDefaultListeners(true);
    tng.run();
    List<XmlSuite> failed =
        new Parser(new File(mTempDirectory, "testng-failed.xml").getAbsolutePath()).parseToList();
    assertThat(failed).hasSize(1);
    assertThat(failed.get(0).getTests()).hasSize(1);
    assertThat(failed.get(0).getTests().get(0).getXmlDependencyGroups())
        .containsExactly(entry("run", "setup"));

    // The method that depends on the failed one is skipped again, not run.
    TestListenerAdapter tla = rerunFailedXml();
    assertTestResultsEqual(tla.getFailedTests(), Collections.singletonList("setup"));
    assertTestResultsEqual(tla.getSkippedTests(), Collections.singletonList("run"));
    assertThat(tla.getPassedTests()).isEmpty();
  }

  @Test(description = "github-1297")
  public void testInclusionOfPassedTestsDependOnFailedGroup() {
    triggerTest(
        GroupDependPassSample.class.getPackage().getName(),
        false,
        DEPENDENT_GROUP,
        DEPENDENCY_GROUP);
    String[] substitutions = new String[] {GroupDependFailureSample.class.getName()};
    runAssertions(mTempDirectory, substitutions, "<class name=\"%s\">", 1);
    substitutions = new String[] {GroupDependPassSample.class.getName()};
    runAssertions(mTempDirectory, substitutions, "<class name=\"%s\">", 1);
    substitutions = new String[] {"baseBeforeTest", "baseBeforeClassAlwaysRun"};
    runAssertions(mTempDirectory, substitutions, "<include name=\"%s\"/>", 2);
    substitutions = new String[] {"newTest1", "newTest2"};
    runAssertions(mTempDirectory, substitutions, "<include name=\"%s\"/>", 1);
  }

  private void triggerTest(
      String packageName, boolean applyGroupSelectionAtTest, String... groups) {
    final XmlSuite suite = createXmlSuite("1297_suite");

    final XmlTest xmlTest = createXmlTestWithPackages(suite, "1297_test", packageName);
    if (applyGroupSelectionAtTest) {
      createXmlGroups(xmlTest, groups);
    } else {
      createXmlGroups(suite, groups);
    }
    TestNG tng = create(mTempDirectory.toPath(), suite);
    tng.setUseDefaultListeners(true);
    tng.run();
  }

  private void triggerTest(String packageName) {
    final XmlSuite suite = createXmlSuite("1297_suite");

    createXmlTestWithPackages(suite, "1297_test", packageName);
    TestNG tng = create(mTempDirectory.toPath(), suite);
    tng.setUseDefaultListeners(true);
    tng.run();
  }

  private void testFailedReporter(String[] expectedMethods, String expectedLine, Class<?>... cls) {
    triggerTest(cls);
    runAssertions(mTempDirectory, expectedMethods, expectedLine);
  }

  private void triggerTest(Class<?>... cls) {
    TestNG tng = create(mTempDirectory.toPath(), cls);
    tng.setUseDefaultListeners(true);
    tng.run();
  }

  private TestListenerAdapter rerunFailedXml() {
    File rerunDir = createDirInTempDir("testng-2940-rerun");
    try {
      TestListenerAdapter tla = new TestListenerAdapter();
      TestNG rerun = create();
      rerun.addListener(tla);
      rerun.setUseDefaultListeners(true);
      rerun.setOutputDirectory(rerunDir.getAbsolutePath());
      rerun.setTestSuites(
          Collections.singletonList(
              new File(mTempDirectory, "testng-failed.xml").getAbsolutePath()));
      rerun.run();
      return tla;
    } finally {
      deleteDir(rerunDir);
    }
  }

  static void runAssertions(File outputDir, String[] expectedMethods, String expectedLine) {
    runAssertions(outputDir, expectedMethods, expectedLine, 1);
  }

  private static void runAssertions(
      File outputDir, String[] expectedMethods, String expectedLine, int expected) {
    File failed = new File(outputDir, "testng-failed.xml");
    for (String s : expectedMethods) {
      List<String> resultLines = new ArrayList<>();
      assertThat(failed.exists())
          .withFailMessage(format("File %s not exists", failed.getName()))
          .isTrue();
      grep(failed, format(expectedLine, s), resultLines);

      assertThat(resultLines.size())
          .withFailMessage(format("Matched lines:\n %s", join(",\n", resultLines)))
          .isEqualTo(expected);
    }
  }
}
