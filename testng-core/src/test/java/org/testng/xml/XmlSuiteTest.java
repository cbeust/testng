package org.testng.xml;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.FilePermission;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.Permission;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.testng.ITestNGListener;
import org.testng.TestNG;
import org.testng.TestNGException;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.internal.ExitCode;
import org.testng.xml.XmlSuite.ParallelMode;
import org.testng.xml.github1533.SuiteCounter;
import org.testng.xml.github1874.TestClassSample;
import org.testng.xml.internal.Parser;
import org.testng.xml.issue2866.ATestClassSample;
import org.testng.xml.issue2866.BTestClassSample;
import org.testng.xml.issue2866.ThreadCountingSuiteAlteringListener;
import test.SimpleBaseTest;

public class XmlSuiteTest extends SimpleBaseTest {

  private static boolean parentSuiteTestExecuted;

  public static class ParentSuiteTest {
    @Test
    public void shouldNotRunWhenChildSuiteIsMissing() {
      parentSuiteTestExecuted = true;
    }
  }

  @Test(description = "GITHUB-3388")
  public void toXmlReportsUnnamedPackage() {
    XmlSuite suite = new XmlSuite();
    suite.setName("s");
    XmlTest test = new XmlTest(suite);
    test.setName("t");
    test.setPackages(Collections.singletonList(new XmlPackage()));

    assertThatThrownBy(suite::toXml)
        .isInstanceOf(NullPointerException.class)
        .hasMessage("<package> has no name");
  }

  @Test(description = "GITHUB-3388")
  public void toXmlReportsUnnamedDefineOnTestLevelGroups() {
    XmlSuite suite = new XmlSuite();
    suite.setName("s");
    XmlTest test = new XmlTest(suite);
    test.setName("t");
    XmlDefine define = new XmlDefine();
    define.onElement("g1");
    XmlGroups groups = new XmlGroups();
    groups.addDefine(define);
    test.setGroups(groups);

    assertThatThrownBy(suite::toXml)
        .isInstanceOf(NullPointerException.class)
        .hasMessage("<define> has no name");
  }

  @Test
  public void testIncludedAndExcludedGroups() {
    XmlSuite suite = new XmlSuite();
    suite.addIncludedGroup("foo");
    suite.addExcludedGroup("bar");
    assertThat(suite.getIncludedGroups()).containsExactly("foo");
    assertThat(suite.getExcludedGroups()).containsExactly("bar");
  }

  @Test
  public void testIncludedAndExcludedGroupsWithRun() {
    XmlRun xmlRun = new XmlRun();
    xmlRun.onInclude("foo");
    xmlRun.onExclude("bar");
    XmlGroups groups = new XmlGroups();
    groups.setRun(xmlRun);
    XmlSuite suite = new XmlSuite();
    suite.setGroups(groups);
    assertThat(suite.getIncludedGroups()).containsExactly("foo");
    assertThat(suite.getExcludedGroups()).containsExactly("bar");
  }

  @Test(description = "GITHUB-3571")
  public void unreadableRootSuiteIsNotClassifiedAsChildFailure() throws IOException {
    Path rootDirectory = Files.createTempDirectory("testng-root-suite-");
    XmlSuite suite = parentSuite("missing-child.xml");
    addParentSuiteTest(suite);
    suite.setFileName(rootDirectory.toString());
    parentSuiteTestExecuted = false;
    TestNG testNG = create();
    testNG.setXmlSuites(List.of(suite));

    for (int attempt = 0; attempt < 2; attempt++) {
      assertThatThrownBy(testNG::run).isInstanceOf(TestNGException.class);
      assertThat(testNG.getStatus()).isEqualTo(ExitCode.FAILED);
      assertThat(parentSuiteTestExecuted).isFalse();
    }
  }

  @Test(description = "GITHUB-3571")
  public void childFailureWithRequestedClassesIsNotAnOnlySuiteFailure() throws IOException {
    Path directory = Files.createTempDirectory("testng-child-with-classes-");
    Path parent = directory.resolve("parent.xml");
    writeSuite(parent, parentSuite(directory.resolve("missing.xml").toString()));
    parentSuiteTestExecuted = false;
    TestNG testNG = create();
    testNG.setTestSuites(List.of(parent.toString()));
    testNG.setTestClasses(new Class<?>[] {ParentSuiteTest.class});

    for (int attempt = 0; attempt < 2; attempt++) {
      assertThatThrownBy(testNG::run).isInstanceOf(TestNGException.class);
      assertThat(testNG.getStatus()).isEqualTo(ExitCode.FAILED);
      assertThat(parentSuiteTestExecuted).isFalse();
    }
  }

  @DataProvider(name = "commandLineSelections")
  public Object[][] commandLineSelections() {
    return new Object[][] {{"classes"}, {"methods"}, {"packages"}};
  }

  @Test(description = "GITHUB-3571", dataProvider = "commandLineSelections")
  public void childFailureOfProgrammaticSuiteWithCommandLineSelectionReportsFailure(
      String selection) throws IOException {
    Path directory = Files.createTempDirectory("testng-programmatic-with-" + selection + "-");
    XmlSuite suite = parentSuite(directory.resolve("missing.xml").toString());
    addParentSuiteTest(suite);
    parentSuiteTestExecuted = false;
    TestNG testNG = create();
    String method = ParentSuiteTest.class.getName() + ".shouldNotRunWhenChildSuiteIsMissing";
    switch (selection) {
      case "classes":
        // setTestClasses removes the XmlSuite objects set before it, so it goes first.
        testNG.setTestClasses(new Class<?>[] {ParentSuiteTest.class});
        break;
      case "methods":
        testNG.setCommandLineMethods(List.of(method));
        break;
      case "packages":
        testNG.setTestPackages(List.of(new XmlPackage("org.testng.xml.github1874")));
        break;
      default:
        throw new IllegalArgumentException(selection);
    }
    testNG.setXmlSuites(List.of(suite));

    for (int attempt = 0; attempt < 2; attempt++) {
      assertThatThrownBy(testNG::run).isInstanceOf(TestNGException.class);
      assertThat(testNG.getStatus()).isEqualTo(ExitCode.FAILED);
      assertThat(parentSuiteTestExecuted).isFalse();
    }
  }

  @Test(description = "GITHUB-3571")
  public void childFailureWithMultipleRequestedSuitesReportsFailure() throws IOException {
    Path directory = Files.createTempDirectory("testng-multiple-suites-");
    Path parent = directory.resolve("parent.xml");
    Path other = directory.resolve("other.xml");
    writeSuite(parent, parentSuite(directory.resolve("missing.xml").toString()));
    XmlSuite otherSuite = new XmlSuite();
    otherSuite.setName("other");
    addParentSuiteTest(otherSuite);
    writeSuite(other, otherSuite);
    parentSuiteTestExecuted = false;
    TestNG testNG = create();
    testNG.setTestSuites(List.of(parent.toString(), other.toString()));

    for (int attempt = 0; attempt < 2; attempt++) {
      assertThatThrownBy(testNG::run).isInstanceOf(TestNGException.class);
      assertThat(testNG.getStatus()).isEqualTo(ExitCode.FAILED);
      assertThat(parentSuiteTestExecuted).isFalse();
    }
  }

  @Test(description = "GITHUB-3571")
  public void childPathResolutionFailureIsClassifiedAsChildFailure() throws IOException {
    Path directory = Files.createTempDirectory("testng-child-path-");
    Path parent = directory.resolve("parent.xml");
    writeSuite(parent, parentSuite("x".repeat(5000)));
    TestNG testNG = create();
    testNG.setTestSuites(List.of(parent.toString()));

    for (int attempt = 0; attempt < 2; attempt++) {
      assertThatThrownBy(testNG::run).isInstanceOf(TestNGException.class);
      assertThat(testNG.getStatus()).isEqualTo(ExitCode.HAS_NO_TEST);
    }
  }

  @Test(description = "GITHUB-3571")
  @SuppressWarnings("removal")
  public void childPathSecurityFailureIsClassifiedAsChildFailure() throws IOException {
    Path directory = Files.createTempDirectory("testng-child-path-security-");
    Path parent = directory.resolve("parent.xml");
    String deniedChild = "denied-" + UUID.randomUUID() + ".xml";
    writeSuite(parent, parentSuite(deniedChild));
    TestNG testNG = create();
    testNG.setTestSuites(List.of(parent.toString()));

    SecurityManager previous = System.getSecurityManager();
    try {
      System.setSecurityManager(new DenyReadSecurityManager(deniedChild));
    } catch (UnsupportedOperationException e) {
      // Java 18 and later refuse a SecurityManager by default, and Java 24 always does, so the
      // case cannot arise there. The test returns rather than skips: the execution inventory
      // records one outcome for every Java version that CI runs.
      return;
    }
    try {
      for (int attempt = 0; attempt < 2; attempt++) {
        assertThatThrownBy(testNG::run)
            .isInstanceOf(TestNGException.class)
            .hasRootCauseInstanceOf(SecurityException.class);
        assertThat(testNG.getStatus()).isEqualTo(ExitCode.HAS_NO_TEST);
      }
    } finally {
      System.setSecurityManager(previous);
    }
  }

  @Test(description = "GITHUB-3571")
  public void missingChildSuiteFileFailsRun() {
    String missingSuiteFile =
        Path.of(
                System.getProperty("java.io.tmpdir"),
                "testng-missing-suite-" + UUID.randomUUID() + ".xml")
            .toString();
    XmlSuite suite = parentSuite(missingSuiteFile);
    addParentSuiteTest(suite);

    parentSuiteTestExecuted = false;
    TestNG testNG = create();
    testNG.setXmlSuites(List.of(suite));

    assertThatThrownBy(testNG::run)
        .isInstanceOf(TestNGException.class)
        .hasMessageContaining("Failed to parse suite: " + missingSuiteFile);
    assertThat(testNG.getStatus()).isEqualTo(ExitCode.HAS_NO_TEST);
    assertThat(parentSuiteTestExecuted).isFalse();
  }

  @Test(description = "GITHUB-3571")
  public void malformedChildOfProgrammaticSuiteHasNoTests() throws IOException {
    Path child = Files.createTempFile("testng-malformed-child-", ".xml");
    Files.writeString(child, "<suite>");
    TestNG testNG = create();
    testNG.setXmlSuites(List.of(parentSuite(child.toString())));

    assertThatThrownBy(testNG::run).isInstanceOf(TestNGException.class);
    assertThat(testNG.getStatus()).isEqualTo(ExitCode.HAS_NO_TEST);
  }

  @Test(description = "GITHUB-3571")
  public void missingChildSuiteFileFailsRunWhenSetTestSuitesIsUsed() throws IOException {
    Path directory = Files.createTempDirectory("testng-parent-&-");
    Path parentSuite = directory.resolve("parent.xml");
    Path missingSuite =
        parentSuite.resolveSibling("testng-missing-child-" + UUID.randomUUID() + ".xml");
    XmlSuite suite = parentSuite(missingSuite.toString());
    addParentSuiteTest(suite);
    writeSuite(parentSuite, suite);
    assertThat(Files.readString(parentSuite)).contains("&amp;");

    parentSuiteTestExecuted = false;
    TestNG testNG = create();
    testNG.setTestSuites(List.of(parentSuite.toString()));

    assertThatThrownBy(testNG::run)
        .isInstanceOf(TestNGException.class)
        .hasMessageContaining("Failed to parse suite: " + parentSuite)
        .hasStackTraceContaining(missingSuite.toString());
    assertThat(testNG.getStatus()).isEqualTo(ExitCode.HAS_NO_TEST);
    assertThat(parentSuiteTestExecuted).isFalse();
  }

  @Test(description = "GITHUB-3571")
  public void childParseFailureReportsTheSuiteFilePassedToParser() throws IOException {
    Path directory = Files.createTempDirectory("testng-retained-suite-file-&-");
    Path parentSuite = directory.resolve("parent.xml");
    Path missingSuite = directory.resolve("missing.xml");
    writeSuite(parentSuite, parentSuite(missingSuite.toString()));

    XmlSuite unparsedSuite = parentSuite(missingSuite.toString());
    unparsedSuite.setFileName(parentSuite.toString());
    TestNG testNG = create();
    testNG.setXmlSuites(List.of(unparsedSuite));

    assertThatThrownBy(testNG::run)
        .isInstanceOf(TestNGException.class)
        .hasMessageContaining("Failed to parse suite: " + parentSuite);
    assertThat(testNG.getStatus()).isEqualTo(ExitCode.HAS_NO_TEST);
  }

  @Test(description = "GITHUB-3571")
  public void suiteInitializationRecoversWhenChildFileBecomesAvailable() throws IOException {
    Path directory = Files.createTempDirectory("testng-suite-retry-");
    Path childSuite = directory.resolve("child.xml");
    Path missingSuite = directory.resolve("missing.xml");
    Path parentSuite = directory.resolve("parent.xml");
    XmlSuite child = new XmlSuite();
    child.setName("Child");
    XmlTest childTest = new XmlTest(child);
    childTest.setName("child");
    childTest.setXmlClasses(List.of(new XmlClass(TestClassSample.class)));
    writeSuite(childSuite, child);
    XmlSuite parent = parentSuite(childSuite.toString(), missingSuite.toString());
    writeSuite(parentSuite, parent);

    TestNG testNG = create();
    testNG.setTestSuites(List.of(parentSuite.toString()));

    assertThatThrownBy(testNG::run).isInstanceOf(TestNGException.class);
    assertThat(testNG.getStatus()).isEqualTo(ExitCode.HAS_NO_TEST);

    writeSuite(missingSuite, child);
    testNG.run();
    assertThat(testNG.getStatus()).isEqualTo(0);
  }

  @Test(description = "GITHUB-3571")
  public void programmaticSuiteInitializationRecoversAfterConfigurationCorrection()
      throws IOException {
    Path directory = Files.createTempDirectory("testng-programmatic-suite-retry-");
    Path childSuite = directory.resolve("child.xml");
    XmlSuite child = new XmlSuite();
    child.setName("Recovered child");
    XmlTest childTest = new XmlTest(child);
    childTest.setName("recovered");
    childTest.setXmlClasses(List.of(new XmlClass(TestClassSample.class)));

    XmlSuite parent = parentSuite(directory.resolve("missing.xml").toString());
    TestNG testNG = create();
    testNG.setXmlSuites(List.of(parent));

    assertThatThrownBy(testNG::run).isInstanceOf(TestNGException.class);
    assertThat(testNG.getStatus()).isEqualTo(ExitCode.HAS_NO_TEST);

    writeSuite(childSuite, child);
    parent.setSuiteFiles(List.of(childSuite.toString()));
    testNG.run();
    assertThat(testNG.getStatus()).isEqualTo(0);
  }

  @Test(description = "GITHUB-3571")
  public void failedChildDtdHasNoTests() throws IOException {
    Path directory = Files.createTempDirectory("testng-suite-dtd-");
    Path suite = directory.resolve("parent.xml");
    Path childSuite = directory.resolve("child.xml");
    Path missingDtd = directory.resolve("missing.dtd");
    writeSuite(suite, parentSuite(childSuite.toString()));
    writeSuiteWithDoctype(childSuite, missingDtd, new XmlSuite());

    String previousValidationMode = System.getProperty("testng.xml.validation");
    System.setProperty("testng.xml.validation", "strict");
    try {
      TestNG testNG = create();
      testNG.setTestSuites(List.of(suite.toString()));

      assertThatThrownBy(testNG::run)
          .isInstanceOf(TestNGException.class)
          .hasRootCauseInstanceOf(org.xml.sax.SAXParseException.class);
      assertThat(testNG.getStatus()).isEqualTo(ExitCode.HAS_NO_TEST);
    } finally {
      if (previousValidationMode == null) {
        System.clearProperty("testng.xml.validation");
      } else {
        System.setProperty("testng.xml.validation", previousValidationMode);
      }
    }
  }

  @Test(description = "GITHUB-3571")
  public void parentSuiteParseFailureReturnsFailureStatus() throws IOException {
    Path directory = Files.createTempDirectory("testng-parent-suite-dtd-");
    Path suite = directory.resolve("parent.xml");
    Path missingDtd = directory.resolve("missing.dtd");
    writeSuiteWithDoctype(suite, missingDtd, new XmlSuite());

    String previousValidationMode = System.getProperty("testng.xml.validation");
    System.setProperty("testng.xml.validation", "strict");
    try {
      TestNG testNG = create();
      testNG.setTestSuites(List.of(suite.toString()));

      assertThatThrownBy(testNG::run)
          .isInstanceOf(TestNGException.class)
          .hasRootCauseInstanceOf(org.xml.sax.SAXParseException.class);
      assertThat(testNG.getStatus()).isEqualTo(ExitCode.FAILED);
    } finally {
      if (previousValidationMode == null) {
        System.clearProperty("testng.xml.validation");
      } else {
        System.setProperty("testng.xml.validation", previousValidationMode);
      }
    }
  }

  @Test(dataProvider = "dp", description = "GITHUB-778")
  public void testTimeOut(String timeout, int size, int lineNumber) {
    XmlSuite suite = new XmlSuite();
    suite.setTimeOut(timeout);
    StringReader stringReader = new StringReader(suite.toXml());
    List<String> resultLines = new ArrayList<>();
    List<Integer> lineNumbers = grep(stringReader, "time-out=\"1000\"", resultLines);
    assertThat(lineNumbers).size().isEqualTo(size);
    assertThat(resultLines).size().isEqualTo(size);
    if (size > 0) {
      assertThat(lineNumbers.get(size - 1)).isEqualTo(lineNumber);
    }
  }

  /**
   * The expected line number is 1 rather than 2 because the output no longer opens with a doctype:
   * a suite now declares its schema on the {@code <suite>} element itself, so that element moved up
   * a line.
   */
  @DataProvider(name = "dp")
  public Object[][] getData() {
    return new Object[][] {
      {"1000", 1, 1},
      {"", 0, 0}
    };
  }

  @Test(description = "GITHUB-1668")
  public void ensureNoExceptionsAreRaisedWhenMethodSelectorsDefinedAtSuiteLevel()
      throws IOException {
    Parser parser = new Parser("src/test/resources/xml/issue1668.xml");
    List<XmlSuite> suites = parser.parseToList();
    XmlSuite xmlsuite = suites.get(0);
    TestNG testNG = create();
    testNG.setScriptSelectionEnabled(true);
    testNG.setXmlSuites(suites);
    testNG.setUseDefaultListeners(false);
    testNG.run();
    // Trigger a call to "toXml()" to ensure that there is no exception raised.
    assertThat(xmlsuite.toXml()).isNotEmpty();
  }

  @Test(description = "GITHUB-435")
  public void ensureSuiteLevelPackageIsAppliedToAllTests() throws IOException {
    Parser parser = new Parser("src/test/resources/xml/issue435.xml");
    List<XmlSuite> suites = parser.parseToList();
    XmlSuite xmlsuite = suites.get(0);
    assertThat(xmlsuite.getTests().get(0).getClasses().size()).isEqualTo(0);
    TestNG testNG = create();
    testNG.setXmlSuites(suites);
    testNG.setUseDefaultListeners(false);
    testNG.run();
    assertThat(xmlsuite.getTests().get(0).getClasses().size()).isEqualTo(1);
  }

  @Test(description = "GITHUB-1674")
  public void ensureSuiteLevelBeanshellIsAppliedToAllTests() throws IOException {
    PrintStream current = System.out;
    StringOutputStream stream = new StringOutputStream();
    try {
      System.setOut(new PrintStream(stream));
      Parser parser = new Parser("src/test/resources/xml/issue1674.xml");
      List<XmlSuite> suites = parser.parseToList();
      XmlSuite xmlsuite = suites.get(0);
      assertThat(xmlsuite.getTests().get(0).getMethodSelectors().size()).isEqualTo(0);
      TestNG testNG = create();
      testNG.setScriptSelectionEnabled(true);
      testNG.setXmlSuites(suites);
      testNG.setUseDefaultListeners(false);
      testNG.run();
      assertThat(xmlsuite.getTests().get(0).getMethodSelectors().size()).isEqualTo(1);
      assertThat(stream.toString()).contains(Arrays.asList("rajni", "kamal", "mgr"));
    } finally {
      System.setOut(current);
    }
  }

  @Test(description = "GITHUB-2866")
  public void ensureSuiteLevelThreadCountsAreInheritedInTestTags() {
    XmlSuite xmlSuite = new XmlSuite();
    xmlSuite.setName("Sample_suite");
    xmlSuite.setThreadCount(1);
    xmlSuite.setParallel(ParallelMode.CLASSES);
    XmlTest xmlTest = new XmlTest(xmlSuite);
    xmlTest.setName("Sample_test");
    xmlTest.setClasses(
        Arrays.asList(new XmlClass(ATestClassSample.class), new XmlClass(BTestClassSample.class)));
    xmlTest.setThreadCount(5);
    xmlTest.setParallel(ParallelMode.CLASSES);
    TestNG testng = create(xmlSuite);
    ThreadCountingSuiteAlteringListener listener = new ThreadCountingSuiteAlteringListener();
    testng.addListener(listener);
    testng.run();
    assertThat(listener.getThreadIds("Sample_test_cloned")).hasSize(2);
  }

  @Test(description = "GITHUB-1533")
  public void testScenarioWithChildSuites() {
    String suiteFile = "src/test/resources/xml/github1533/parent.xml";
    runTests(suiteFile, 1, 2, "GitHub1533_Suite", "GitHub1533_Parent_Suite");
  }

  @Test(description = "GITHUB-1533")
  public void testScenarioWithNoChildSuites() {
    String suiteFile = "src/test/resources/xml/github1533/child.xml";
    runTests(suiteFile, 0, 1, "GitHub1533_Suite");
  }

  @Test(description = "GITHUB-1874")
  // We are explicitly not including any assertions here because the intent of this test is to
  // ensure that there are no exceptions triggered related to circular dependency.
  public void testEnsureNoCyclicDependencyTriggered() {
    XmlSuite suite = createXmlSuite("sample_suite");
    XmlTest test = createXmlTest(suite, "sample_test");
    XmlClass entryOne = new XmlClass(TestClassSample.class);
    createXmlInclude(entryOne, "testMethodTwo");
    test.getClasses().add(entryOne);
    XmlClass entryTwo = new XmlClass(TestClassSample.class);
    createXmlInclude(entryTwo, "testMethodOne");
    test.getClasses().add(entryTwo);
    TestNG testng = create(suite);
    testng.run();
  }

  /**
   * This test checks that TestNG can handle duplicate child suites when we have the following set
   * of files:
   *
   * <p>- parent-suite-with-duplicate-child -> [child-suite-1, children/child-suite-3, child-suite1,
   * children/child-suite-3] - children/child-suite-3 -> [../child-suite-2, child-suite-4,
   * morechildren/child-suite-5]
   *
   * <p>SHOULD return a XmlSuite object with following structure:
   *
   * <p>parent-suite-with-duplicate-child ├───child-suite-1 ├───child-suite-3 │ ├───child-suite-2 │
   * ├───child-suite-4 │ └───child-suite-5 ├───child-suite-1(0) └───child-suite-3(0)
   * ├───child-suite-2(0) ├───child-suite-4(0) └───child-suite-5(0)
   *
   * <p>but NOT like:
   *
   * <p>parent-suite-with-duplicate-child ├───child-suite-1 ├───child-suite-3 ├───child-suite-1(0)
   * └───child-suite-3(0) ├───child-suite-2 ├───child-suite-4 ├───child-suite-5 ├───child-suite-2(0)
   * ├───child-suite-4(0) └───child-suite-5(0)
   *
   * <p>Check the <code>checksuitesinitialization</code> folder under test resources
   */
  @Test(description = "GITHUB-1850")
  public void checkDuplicateChildSuites() throws IOException {
    String path =
        getPathToResource("checksuitesinitialization/parent-suite-with-duplicate-child.xml");
    Parser parser = new Parser(path);
    List<XmlSuite> suites = parser.parseToList();
    XmlSuite rootSuite = suites.get(0);
    assertThat(rootSuite.getChildSuites().size()).isEqualTo(4);

    XmlSuite suite3 = rootSuite.getChildSuites().get(1);
    assertThat(suite3.getName()).isEqualTo("Child Suite 3");
    assertThat(suite3.getChildSuites().size()).isEqualTo(3);

    XmlSuite suite3_0 = rootSuite.getChildSuites().get(3);
    assertThat(suite3.getName()).isEqualTo("Child Suite 3");
    assertThat(suite3_0.getChildSuites().size()).isEqualTo(3);

    XmlSuite suite5 = suite3.getChildSuites().get(2);
    assertThat(suite5.getName()).isEqualTo("Child Suite 5");
    assertThat(suite5.getTests().size()).isEqualTo(1);

    XmlSuite suite5_0 = suite3_0.getChildSuites().get(2);
    assertThat(suite5_0.getName()).isEqualTo("Child Suite 5");
    assertThat(suite5_0.getTests().size()).isEqualTo(1);
  }

  private static void runTests(
      String suiteFile, int childSuitesCount, int suiteCounter, String... suiteNames) {
    List<XmlSuite> suites;
    try {
      suites = new Parser(suiteFile).parseToList();
    } catch (IOException e) {
      throw new TestNGException(e);
    }
    assertThat(suites.size()).isEqualTo(1);
    assertThat(suites.get(0).getChildSuites().size()).isEqualTo(childSuitesCount);
    TestNG testng = create(suites);
    SuiteCounter listener = new SuiteCounter();
    testng.addListener((ITestNGListener) listener);
    testng.run();
    assertThat(listener.getCounter()).isEqualTo(suiteCounter);
    assertThat(listener.getSuiteNames()).containsExactly(suiteNames);
  }

  private static XmlSuite parentSuite(String... suiteFiles) {
    XmlSuite suite = new XmlSuite();
    suite.setName("Parent");
    suite.setSuiteFiles(List.of(suiteFiles));
    return suite;
  }

  private static void addParentSuiteTest(XmlSuite suite) {
    XmlTest test = new XmlTest(suite);
    test.setName("parent test");
    test.setXmlClasses(List.of(new XmlClass(ParentSuiteTest.class)));
  }

  private static void writeSuite(Path path, XmlSuite suite) throws IOException {
    Files.writeString(path, suite.toXml());
  }

  private static void writeSuiteWithDoctype(Path path, Path dtd, XmlSuite suite)
      throws IOException {
    suite.setName("Suite");
    String xml = suite.toXml();
    String doctype = "<!DOCTYPE suite SYSTEM \"" + dtd.toUri() + "\">";
    int declarationEnd = xml.indexOf("?>");
    if (declarationEnd < 0) {
      xml = doctype + System.lineSeparator() + xml;
    } else {
      int insertAt = declarationEnd + 2;
      xml =
          xml.substring(0, insertAt)
              + System.lineSeparator()
              + doctype
              + System.lineSeparator()
              + xml.substring(insertAt);
    }
    Files.writeString(path, xml);
  }

  /** Denies reading one file name and allows everything else, including its own removal. */
  @SuppressWarnings("removal")
  private static final class DenyReadSecurityManager extends SecurityManager {
    private final String deniedFileName;

    DenyReadSecurityManager(String deniedFileName) {
      this.deniedFileName = deniedFileName;
    }

    @Override
    public void checkPermission(Permission permission) {
      if (permission instanceof FilePermission
          && permission.getActions().contains("read")
          && permission.getName().endsWith(deniedFileName)) {
        throw new SecurityException("Reading " + permission.getName() + " is denied");
      }
    }

    @Override
    public void checkPermission(Permission permission, Object context) {
      checkPermission(permission);
    }
  }

  static class StringOutputStream extends OutputStream {
    private final StringBuilder string = new StringBuilder();

    @Override
    public void write(int b) {
      this.string.append((char) b);
    }

    // Netbeans IDE automatically overrides this toString()
    @Override
    public String toString() {
      return this.string.toString();
    }
  }
}
