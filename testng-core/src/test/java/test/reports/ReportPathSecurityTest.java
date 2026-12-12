package test.reports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import org.testng.IResultMap;
import org.testng.ISuite;
import org.testng.ISuiteResult;
import org.testng.ITestContext;
import org.testng.ITestNGMethod;
import org.testng.SkipException;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.TestNGException;
import org.testng.annotations.AfterClass;
import org.testng.annotations.Test;
import org.testng.internal.reporters.ReportPathResolver;
import org.testng.reporters.FailedReporter;
import org.testng.reporters.JUnitReportReporter;
import org.testng.reporters.JUnitXMLReporter;
import org.testng.reporters.PerSuiteXMLReporter;
import org.testng.reporters.SuiteHTMLReporter;
import org.testng.reporters.TestHTMLReporter;
import org.testng.reporters.XMLReporter;
import org.testng.reporters.XMLReporterConfig;
import org.testng.reporters.XMLStringBuffer;
import org.testng.reporters.XMLSuiteResultWriter;
import org.testng.xml.XmlClass;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;

public class ReportPathSecurityTest {
  private static final String SENTINEL = "outside report sentinel";
  private final List<Path> temporaryDirectories = new ArrayList<>();

  @Test
  public void testHtmlReporterStaysWithinOutputDirectory() throws Exception {
    Path base = tempDirectory();
    Path output = base.resolve("out");
    Files.createDirectories(output);
    Path outside = base.resolve("outside");
    Files.createDirectories(outside);
    Path html = outside.resolve("report-test.html");
    Files.writeString(html, SENTINEL, StandardCharsets.UTF_8);

    TestNG runner = runner(output, "../outside");
    runner.setUseDefaultListeners(true);
    runner.addListener(new TestHTMLReporter());
    runner.run();

    assertThat(runner.getStatus()).isZero();
    assertThat(output.resolve("index.html")).exists();
    assertThat(Files.readString(html)).isEqualTo(SENTINEL);
    assertThat(
            output.resolve(ReportPathResolver.component("../outside")).resolve("report-test.html"))
        .exists();
  }

  @Test
  public void junitXmlReporterStaysWithinOutputDirectory() throws Exception {
    Path base = tempDirectory();
    Path output = base.resolve("out");
    Files.createDirectories(output);
    Path outside = base.resolve("outside");
    Files.createDirectories(outside);
    Path xml = outside.resolve("report-test.xml");
    Files.writeString(xml, SENTINEL, StandardCharsets.UTF_8);

    TestNG runner = runner(output, "../outside");
    runner.setUseDefaultListeners(false);
    runner.addListener(new JUnitXMLReporter());
    runner.run();

    assertThat(runner.getStatus()).isZero();
    assertThat(Files.readString(xml)).isEqualTo(SENTINEL);
    assertThat(
            output.resolve(ReportPathResolver.component("../outside")).resolve("report-test.xml"))
        .exists();
  }

  @Test
  public void junitXmlReporterRejectsSuiteDirectorySymlink() throws Exception {
    Path base = tempDirectory();
    Path output = Files.createDirectory(base.resolve("out"));
    Path outside = Files.createDirectory(base.resolve("outside"));
    Path sentinel = outside.resolve("report-test.xml");
    Files.writeString(sentinel, SENTINEL, StandardCharsets.UTF_8);
    createSymlinkOrSkip(output.resolve("ordinary"), outside);
    TestNG runner = runner(output, "ordinary");
    runner.setUseDefaultListeners(false);
    runner.addListener(new JUnitXMLReporter());

    runner.run();

    assertThat(runner.getStatus()).isZero();
    assertThat(Files.readString(sentinel)).isEqualTo(SENTINEL);
  }

  @Test
  public void perSuiteXmlReporterStaysWithinOutputDirectory() throws Exception {
    Path base = tempDirectory();
    Path output = base.resolve("out");
    Files.createDirectories(output);
    Path outside = base.resolve("outside");
    Files.createDirectories(outside);
    Path xml = outside.resolve("testng-results.xml");
    Files.writeString(xml, SENTINEL, StandardCharsets.UTF_8);

    TestNG runner = runner(output, "../outside");
    runner.setUseDefaultListeners(false);
    runner.addListener(new PerSuiteXMLReporter());
    runner.run();

    assertThat(runner.getStatus()).isZero();
    assertThat(Files.readString(xml)).isEqualTo(SENTINEL);
    assertThat(
            output
                .resolve(ReportPathResolver.component("../outside"))
                .resolve("testng-results.xml"))
        .exists();
  }

  @Test
  public void fragmentedXmlReporterStaysWithinOutputDirectory() throws Exception {
    Path base = tempDirectory();
    Path output = base.resolve("out");
    Files.createDirectories(output);
    Path outside = base.resolve("outside");
    Files.createDirectories(outside);
    Path xml = outside.resolve("testng-results.xml");
    Files.writeString(xml, SENTINEL, StandardCharsets.UTF_8);

    TestNG runner = runner(output, "../outside");
    runner.setUseDefaultListeners(false);
    XMLReporter reporter = new XMLReporter();
    reporter.getConfig().setFileFragmentationLevel(XMLReporterConfig.FF_LEVEL_SUITE);
    runner.addListener(reporter);
    runner.run();

    assertThat(runner.getStatus()).isZero();
    assertThat(Files.readString(xml)).isEqualTo(SENTINEL);
    String safeName = ReportPathResolver.component("../outside");
    assertThat(output.resolve(safeName).resolve("testng-results.xml")).exists();
    assertThat(Files.readString(output.resolve("testng-results.xml")))
        .contains(safeName + "/testng-results.xml");
  }

  @Test
  public void fragmentedXmlTestNameStaysWithinOutputDirectory() throws Exception {
    Path base = tempDirectory();
    Path output = base.resolve("out");
    Files.createDirectories(output.resolve("ordinary"));
    Path outside = base.resolve("outside.xml");
    Files.writeString(outside, SENTINEL, StandardCharsets.UTF_8);

    TestNG runner = runner(output, "ordinary", "../../outside");
    runner.setUseDefaultListeners(false);
    XMLReporter reporter = new XMLReporter();
    reporter.getConfig().setFileFragmentationLevel(XMLReporterConfig.FF_LEVEL_SUITE_RESULT);
    runner.addListener(reporter);
    runner.run();

    assertThat(runner.getStatus()).isZero();
    assertThat(Files.readString(outside)).isEqualTo(SENTINEL);
    String safeName = ReportPathResolver.component("../../outside");
    assertThat(output.resolve("ordinary").resolve(safeName + ".xml")).exists();
    assertThat(Files.readString(output.resolve("ordinary").resolve("testng-results.xml")))
        .contains(safeName + ".xml");
  }

  @Test
  @SuppressWarnings("deprecation")
  public void legacyHtmlReporterStaysWithinOutputDirectory() throws Exception {
    Path base = tempDirectory();
    Path output = base.resolve("out");
    Files.createDirectories(output.resolve("old"));
    Path outside = base.resolve("outside");
    Files.createDirectories(outside);
    Path index = outside.resolve("index.html");
    Files.writeString(index, SENTINEL, StandardCharsets.UTF_8);

    TestNG runner = runner(output, "../../outside");
    runner.setUseDefaultListeners(false);
    runner.addListener(new SuiteHTMLReporter());
    runner.run();

    assertThat(runner.getStatus()).isZero();
    assertThat(Files.readString(index)).isEqualTo(SENTINEL);
    String safeName = ReportPathResolver.component("../../outside");
    assertThat(output.resolve("old").resolve(safeName).resolve("index.html")).exists();
    assertThat(Files.readString(output.resolve("old").resolve("index.html")))
        .contains(safeName + "/index.html");
  }

  @Test
  public void ordinaryNamesKeepTheirReportPaths() throws Exception {
    Path output = tempDirectory();
    TestNG runner = runner(output, "Suite (API)");
    runner.setUseDefaultListeners(false);
    runner.addListener(new TestHTMLReporter());

    runner.run();

    assertThat(runner.getStatus()).isZero();
    assertThat(output.resolve("Suite (API)").resolve("report-test.html")).exists();
  }

  @Test
  public void unnamedContextKeepsLegacyHtmlFileName() throws Exception {
    Path output = tempDirectory();
    ITestContext context = mock(ITestContext.class);
    IResultMap emptyResults = mock(IResultMap.class);
    when(context.getStartInstant()).thenReturn(Instant.EPOCH);
    when(context.getEndInstant()).thenReturn(Instant.EPOCH);
    when(context.getPassedTests()).thenReturn(emptyResults);
    when(context.getFailedButWithinSuccessPercentageTests()).thenReturn(emptyResults);
    when(context.getFailedTests()).thenReturn(emptyResults);
    when(context.getSkippedTests()).thenReturn(emptyResults);
    when(context.getIncludedGroups()).thenReturn(new String[0]);
    when(context.getExcludedGroups()).thenReturn(new String[0]);

    TestHTMLReporter.generateLog(
        context,
        null,
        output.toString(),
        Collections.emptyList(),
        Collections.emptyList(),
        Collections.emptyList(),
        Collections.emptyList(),
        Collections.emptyList(),
        Collections.emptyList());

    assertThat(context.getName()).isNull();
    assertThat(output.resolve("null.html")).exists();
    assertThat(ReportPathResolver.component(null)).isEqualTo("null");
  }

  @Test
  public void unnamedContextKeepsLegacyXmlFragmentName() throws Exception {
    Path output = tempDirectory();
    ITestContext context = mock(ITestContext.class);
    ISuite suite = mock(ISuite.class);
    ISuiteResult result = mock(ISuiteResult.class);
    when(suite.getName()).thenReturn("ordinary");
    when(context.getSuite()).thenReturn(suite);
    when(context.getStartInstant()).thenReturn(Instant.EPOCH);
    when(context.getEndInstant()).thenReturn(Instant.EPOCH);
    when(result.getTestContext()).thenReturn(context);
    XMLReporterConfig config = new XMLReporterConfig();
    config.setOutputDirectory(output.toString());
    config.setFileFragmentationLevel(XMLReporterConfig.FF_LEVEL_SUITE_RESULT);
    XMLStringBuffer report = new XMLStringBuffer();

    new XMLSuiteResultWriter(config, null).writeSuiteResult(report, result);

    assertThat(context.getName()).isNull();
    assertThat(output.resolve("ordinary").resolve("null.xml")).exists();
    assertThat(report.toXML()).contains("null.xml");
  }

  @Test
  public void unnamedContextKeepsLegacyJUnitXmlFileName() throws Exception {
    Path output = tempDirectory();
    ITestContext context = mock(ITestContext.class);
    ISuite suite = mock(ISuite.class);
    when(suite.getName()).thenReturn("ordinary");
    when(context.getSuite()).thenReturn(suite);
    when(context.getOutputDirectory()).thenReturn(output.toString());
    when(context.getExcludedMethods()).thenReturn(Collections.emptyList());
    when(context.getAllTestMethods()).thenReturn(new ITestNGMethod[0]);
    when(context.getStartInstant()).thenReturn(Instant.EPOCH);
    when(context.getEndInstant()).thenReturn(Instant.EPOCH);

    new JUnitXMLReporter().onFinish(context);

    assertThat(context.getName()).isNull();
    assertThat(output.resolve("null.xml")).exists();
  }

  @Test
  public void transformedNamesHaveDistinctStablePaths() {
    String encoded = ReportPathResolver.component("part/one");
    assertThat(encoded).isNotEqualTo("part_one");
    assertThat(encoded).isEqualTo(ReportPathResolver.component("part/one"));
    assertThat(ReportPathResolver.component("../outside")).doesNotContain("/");
    assertThat(ReportPathResolver.component("..\\outside")).doesNotContain("\\");
    assertThat(ReportPathResolver.component("/absolute")).doesNotStartWith("/");
    assertThat(ReportPathResolver.component("C:\\absolute")).doesNotContain(":");
    assertThat(ReportPathResolver.component("CON")).isNotEqualTo("CON");
    assertThat(ReportPathResolver.component("COM\u00b9")).isNotEqualTo("COM\u00b9");
    assertThat(ReportPathResolver.component("LPT\u00b2.xml")).isNotEqualTo("LPT\u00b2.xml");
    assertThat(ReportPathResolver.component("a.")).isNotEqualTo("a.");
    assertThat(ReportPathResolver.component("caf\u00e9")).isEqualTo("caf\u00e9");
    assertThat(ReportPathResolver.component("cafe\u0301")).isNotEqualTo("caf\u00e9");
    assertThat(ReportPathResolver.component("A+B")).isEqualTo("A+B");
    assertThat(ReportPathResolver.component("team@domain")).isEqualTo("team@domain");
    assertThat(ReportPathResolver.component(String.valueOf((char) 0xD800)))
        .isNotEqualTo(ReportPathResolver.component(String.valueOf((char) 0xD801)));
    assertThat(
            ReportPathResolver.component(
                "__TESTNG_" + ReportPathResolver.component("part/one").substring(9)))
        .isNotEqualToIgnoringCase(ReportPathResolver.component("part/one"));
  }

  @Test
  public void customXmlFileNameStaysWithinOutputDirectoryAndReferencesFragments() throws Exception {
    Path base = tempDirectory();
    Path output = Files.createDirectory(base.resolve("out"));
    Path outside = base.resolve("outside.xml");
    Files.writeString(outside, SENTINEL, StandardCharsets.UTF_8);
    XMLReporter reporter =
        new XMLReporter() {
          @Override
          public String fileName() {
            return "../outside.xml";
          }
        };
    reporter.getConfig().setFileFragmentationLevel(XMLReporterConfig.FF_LEVEL_SUITE);
    TestNG runner = runner(output, "ordinary");
    runner.setUseDefaultListeners(false);
    runner.addListener(reporter);

    runner.run();

    String safeName = ReportPathResolver.component("../outside.xml");
    assertThat(Files.readString(outside)).isEqualTo(SENTINEL);
    assertThat(output.resolve(safeName)).exists();
    assertThat(output.resolve("ordinary").resolve(safeName)).exists();
    assertThat(Files.readString(output.resolve(safeName))).contains("ordinary/" + safeName);
  }

  @Test
  public void existingXmlFileSymlinkDoesNotOverwriteOutsideFile() throws Exception {
    Path base = tempDirectory();
    Path output = Files.createDirectory(base.resolve("out"));
    Path suiteDirectory = Files.createDirectory(output.resolve("ordinary"));
    Path outside = base.resolve("outside.xml");
    Files.writeString(outside, SENTINEL, StandardCharsets.UTF_8);
    createSymlinkOrSkip(suiteDirectory.resolve("testng-results.xml"), outside);
    TestNG runner = runner(output, "ordinary");
    runner.setUseDefaultListeners(false);
    runner.addListener(new PerSuiteXMLReporter());

    runner.run();

    assertThat(Files.readString(outside)).isEqualTo(SENTINEL);
  }

  @Test
  public void disabledReportersDoNotInspectSuiteDirectory() throws Exception {
    Path base = tempDirectory();
    Path output = Files.createDirectory(base.resolve("out"));
    Path outside = Files.createDirectory(base.resolve("outside"));
    createSymlinkOrSkip(output.resolve("ordinary"), outside);
    TestNG runner = runner(output, "ordinary");
    runner.setUseDefaultListeners(false);

    runner.run();

    assertThat(runner.getStatus()).isZero();
    try (java.util.stream.Stream<Path> files = Files.list(outside)) {
      assertThat(files.count()).isZero();
    }
  }

  @Test
  public void failedReporterStaysWithinOutputDirectory() throws Exception {
    Path base = tempDirectory();
    Path output = Files.createDirectory(base.resolve("out"));
    Path outside = Files.createDirectory(base.resolve("outside"));
    Path sentinel = outside.resolve(FailedReporter.TESTNG_FAILED_XML);
    Files.writeString(sentinel, SENTINEL, StandardCharsets.UTF_8);
    TestNG runner = runner(output, "../outside", "report-test", FailingTest.class);
    runner.setUseDefaultListeners(false);
    TestListenerAdapter listener = new TestListenerAdapter();
    runner.addListener(listener);
    runner.addListener(new FailedReporter());

    runner.run();

    assertThat(runner.getStatus()).isNotZero();
    assertThat(listener.getFailedTests()).hasSize(1);
    assertThat(listener.getFailedTests().get(0).getThrowable())
        .isInstanceOf(AssertionError.class)
        .hasMessage("Expected failure for the failed report");
    assertThat(Files.readString(sentinel)).isEqualTo(SENTINEL);
    assertThat(
            output
                .resolve(ReportPathResolver.component("../outside"))
                .resolve(FailedReporter.TESTNG_FAILED_XML))
        .exists();
  }

  @Test
  public void failedReporterRejectsSuiteDirectorySymlink() throws Exception {
    Path base = tempDirectory();
    Path output = Files.createDirectory(base.resolve("out"));
    Path outside = Files.createDirectory(base.resolve("outside"));
    Path sentinel = outside.resolve(FailedReporter.TESTNG_FAILED_XML);
    Files.writeString(sentinel, SENTINEL, StandardCharsets.UTF_8);
    createSymlinkOrSkip(output.resolve(ReportPathResolver.component("../outside")), outside);
    TestNG runner = runner(output, "../outside", "report-test", FailingTest.class);
    runner.setUseDefaultListeners(false);
    runner.addListener(new FailedReporter());

    runner.run();

    assertThat(runner.getStatus()).isNotZero();
    assertThat(Files.readString(sentinel)).isEqualTo(SENTINEL);
    assertThat(output.resolve(FailedReporter.TESTNG_FAILED_XML)).doesNotExist();
  }

  @Test
  public void junitReportDirectorySymlinkDoesNotOverwriteOutsideFile() throws Exception {
    Path base = tempDirectory();
    Path normalOutput = Files.createDirectory(base.resolve("normal"));
    TestNG normalRunner = runner(normalOutput, "ordinary");
    normalRunner.setUseDefaultListeners(false);
    normalRunner.addListener(new JUnitReportReporter());
    normalRunner.run();
    assertThat(normalRunner.getStatus()).isZero();
    String reportName = "TEST-" + PassingTest.class.getName() + ".xml";
    assertThat(normalOutput.resolve("junitreports").resolve(reportName)).exists();

    Path output = Files.createDirectory(base.resolve("out"));
    Path outside = Files.createDirectory(base.resolve("outside"));
    Path sentinel = outside.resolve(reportName);
    Files.writeString(sentinel, SENTINEL, StandardCharsets.UTF_8);
    createSymlinkOrSkip(output.resolve("junitreports"), outside);
    TestNG runner = runner(output, "ordinary");
    runner.setUseDefaultListeners(false);
    runner.addListener(new JUnitReportReporter());

    runner.run();

    assertThat(Files.readString(sentinel)).isEqualTo(SENTINEL);
  }

  @Test
  public void transformedTestNamesDoNotCollide() throws Exception {
    Path output = tempDirectory();
    XmlSuite suite = new XmlSuite();
    suite.setName("ordinary");
    for (String name : Arrays.asList("part/one", "part_one")) {
      XmlTest test = new XmlTest(suite);
      test.setName(name);
      test.setXmlClasses(Collections.singletonList(new XmlClass(PassingTest.class)));
    }
    TestNG runner = new TestNG();
    runner.setXmlSuites(Collections.singletonList(suite));
    runner.setOutputDirectory(output.toString());
    runner.setUseDefaultListeners(false);
    runner.addListener(new TestHTMLReporter());
    runner.addListener(new JUnitXMLReporter());

    runner.run();

    assertThat(runner.getStatus()).isZero();
    Path suiteDirectory = output.resolve("ordinary");
    assertThat(suiteDirectory.resolve("part_one.html")).exists();
    assertThat(suiteDirectory.resolve(ReportPathResolver.component("part/one") + ".html")).exists();
    assertThat(suiteDirectory.resolve("part_one.xml")).exists();
    assertThat(suiteDirectory.resolve(ReportPathResolver.component("part/one") + ".xml")).exists();
  }

  @Test
  public void existingSuiteDirectorySymlinkIsRejected() throws Exception {
    Path base = tempDirectory();
    Path output = Files.createDirectory(base.resolve("out"));
    Path outside = Files.createDirectory(base.resolve("outside"));
    createSymlinkOrSkip(output.resolve("ordinary"), outside);
    Path sentinel = outside.resolve("report-test.html");
    Files.writeString(sentinel, SENTINEL, StandardCharsets.UTF_8);

    assertThatThrownBy(() -> ReportPathResolver.directory(output.toString(), "ordinary"))
        .isInstanceOf(TestNGException.class)
        .hasMessageContaining("symbolic link");
    TestNG runner = runner(output, "ordinary");
    runner.setUseDefaultListeners(false);
    runner.addListener(new TestHTMLReporter());
    assertThatThrownBy(runner::run).isInstanceOf(TestNGException.class);
    assertThat(Files.readString(sentinel)).isEqualTo(SENTINEL);
  }

  @Test
  public void inspectionFailureDoesNotStopFollowingTests() throws Exception {
    XmlSuite suite = new XmlSuite();
    suite.setName("ordinary");
    for (String name : Arrays.asList("first", "second")) {
      XmlTest test = new XmlTest(suite);
      test.setName(name);
      test.setXmlClasses(Collections.singletonList(new XmlClass(PassingTest.class)));
    }
    Path output = tempDirectory().resolve("reports");
    InspectionFailingReporter reporter = new InspectionFailingReporter();
    TestNG runner = new TestNG();
    runner.setXmlSuites(Collections.singletonList(suite));
    runner.setOutputDirectory(output.toString());
    runner.setUseDefaultListeners(false);
    runner.addListener(reporter);
    TestListenerAdapter listener = new TestListenerAdapter();
    runner.addListener(listener);

    runner.run();

    assertThat(runner.getStatus()).isZero();
    assertThat(listener.getPassedTests()).hasSize(2);
    assertThat(reporter.inspectionAttempts).isEqualTo(2);
    assertThat(reporter.reportWrites).isZero();
    assertThat(output).doesNotExist();
  }

  private static final class InspectionFailingReporter extends TestHTMLReporter {
    private int inspectionAttempts;
    private int reportWrites;

    @Override
    protected void validateDirectory(String outputDirectory) {
      inspectionAttempts++;
      throw new ReportPathResolver.InspectionException(
          "Cannot inspect report directory: " + outputDirectory,
          new IOException("synthetic inspection failure"));
    }

    @Override
    protected void writeReport(
        ITestContext testContext,
        String host,
        String outputDirectory,
        Collection<org.testng.ITestResult> failedConfigurations,
        Collection<org.testng.ITestResult> skippedConfigurations,
        Collection<org.testng.ITestResult> passedTests,
        Collection<org.testng.ITestResult> failedTests,
        Collection<org.testng.ITestResult> skippedTests,
        Collection<org.testng.ITestResult> failedButWithinSuccessPercentageTests) {
      reportWrites++;
    }
  }

  @Test
  public void symbolicLinkBeforeParentSegmentUsesPhysicalOutputRoot() throws Exception {
    Path base = tempDirectory();
    Path nested = Files.createDirectories(base.resolve("other").resolve("nested"));
    Files.createDirectory(base.resolve("other").resolve("out"));
    Files.createDirectory(base.resolve("out"));
    Path outside = Files.createDirectory(base.resolve("outside"));
    createSymlinkOrSkip(base.resolve("link"), nested);
    Path configuredOutput = base.resolve("link").resolve("..").resolve("out");
    Path physicalOutput = configuredOutput.toRealPath();
    assertReportContainment(configuredOutput, physicalOutput, outside, Files::createSymbolicLink);
  }

  @Test
  public void missingOutputUnderSymlinkKeepsReportPathsContained() throws Exception {
    Path workingDirectory = Path.of("").toAbsolutePath();
    Path base = Files.createTempDirectory(workingDirectory, "testng-report-path-");
    temporaryDirectories.add(base);
    Path physicalParent = Files.createDirectory(base.resolve("physical"));
    Path link = base.resolve("link");
    createSymlinkOrSkip(link, physicalParent);
    Path outside = Files.createDirectory(base.resolve("outside"));
    for (boolean relative : Arrays.asList(false, true)) {
      Path configuredOutput = link.resolve(relative ? "relative" : "absolute");
      if (relative) {
        configuredOutput = workingDirectory.relativize(configuredOutput);
      }
      Path physicalOutput = physicalParent.resolve(relative ? "relative" : "absolute");
      assertThat(physicalOutput).doesNotExist();
      assertReportContainment(configuredOutput, physicalOutput, outside, Files::createSymbolicLink);
    }
  }

  @Test
  public void missingOutputAfterSymlinkAndParentUsesPhysicalRoot() throws Exception {
    Path base = tempDirectory();
    Path nested = Files.createDirectories(base.resolve("other").resolve("nested"));
    Path outside = Files.createDirectory(base.resolve("outside"));
    createSymlinkOrSkip(base.resolve("link"), nested);
    Path configuredParent = base.resolve("link").resolve("..");
    Path configuredOutput = configuredParent.resolve("missing");
    Path physicalOutput = configuredParent.toRealPath().resolve("missing");
    assertThat(physicalOutput).doesNotExist();

    assertReportContainment(configuredOutput, physicalOutput, outside, Files::createSymbolicLink);
  }

  @Test
  public void junctionSuiteDirectoryIsRejected() throws Exception {
    if (!System.getProperty("os.name").startsWith("Windows")) {
      throw new SkipException("Requires Windows NTFS junction support");
    }
    Path base = tempDirectory();
    Path output = Files.createDirectory(base.resolve("out"));
    Path outside = Files.createDirectory(base.resolve("outside"));
    assertReportContainment(output, output, outside, ReportPathSecurityTest::createJunction);
  }

  private static void assertReportContainment(
      Path configuredOutput, Path physicalOutput, Path outside, DirectoryLink createLink)
      throws Exception {
    Path sentinel = outside.resolve("testng-results.xml");
    Files.writeString(sentinel, SENTINEL, StandardCharsets.UTF_8);
    assertThat(ReportPathResolver.directory(configuredOutput.toString(), "ordinary"))
        .isEqualTo(configuredOutput.resolve("ordinary"));
    TestNG normalRunner = runner(configuredOutput, "ordinary");
    normalRunner.setUseDefaultListeners(false);
    normalRunner.addListener(new PerSuiteXMLReporter());
    normalRunner.run();
    assertThat(normalRunner.getStatus()).isZero();
    assertThat(Files.isSameFile(configuredOutput, physicalOutput)).isTrue();
    Path derived = physicalOutput.resolve("ordinary");
    Path report = derived.resolve("testng-results.xml");
    assertThat(report).exists();
    Files.delete(report);
    Files.delete(derived);

    try {
      createLink.create(derived, outside);
      assertThatThrownBy(
              () -> ReportPathResolver.directory(configuredOutput.toString(), "ordinary"))
          .isInstanceOf(TestNGException.class);
      assertThatThrownBy(() -> ReportPathResolver.validateDirectory(derived.toString()))
          .isInstanceOf(TestNGException.class);
      TestNG unsafeRunner = runner(configuredOutput, "ordinary");
      unsafeRunner.setUseDefaultListeners(false);
      unsafeRunner.addListener(new PerSuiteXMLReporter());
      unsafeRunner.run();
      assertThat(Files.readString(sentinel)).isEqualTo(SENTINEL);
    } finally {
      Files.deleteIfExists(derived);
    }
  }

  private static void createJunction(Path junction, Path outside) throws Exception {
    Process process =
        new ProcessBuilder("cmd.exe", "/c", "mklink", "/J", junction.toString(), outside.toString())
            .redirectErrorStream(true)
            .start();
    String result = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    assertThat(process.waitFor()).as("Creating junction %s: %s", junction, result).isZero();
  }

  @FunctionalInterface
  private interface DirectoryLink {
    void create(Path link, Path target) throws Exception;
  }

  private static void createSymlinkOrSkip(Path link, Path target) throws IOException {
    try {
      Files.createSymbolicLink(link, target);
    } catch (IOException | UnsupportedOperationException | SecurityException unavailable) {
      throw new SkipException("Symbolic links are unavailable on this filesystem", unavailable);
    }
  }

  private static TestNG runner(Path output, String suiteName) {
    return runner(output, suiteName, "report-test");
  }

  private static TestNG runner(Path output, String suiteName, String testName) {
    return runner(output, suiteName, testName, PassingTest.class);
  }

  private static TestNG runner(Path output, String suiteName, String testName, Class<?> testClass) {
    XmlSuite suite = new XmlSuite();
    suite.setName(suiteName);
    XmlTest test = new XmlTest(suite);
    test.setName(testName);
    test.setXmlClasses(Collections.singletonList(new XmlClass(testClass)));
    TestNG runner = new TestNG();
    runner.setXmlSuites(Collections.singletonList(suite));
    runner.setOutputDirectory(output.toString());
    return runner;
  }

  public static class PassingTest {
    @Test
    public void passes() {}
  }

  public static class FailingTest {
    @Test
    public void fails(ITestContext context) {
      if ("../outside".equals(context.getSuite().getName())) {
        throw new AssertionError("Expected failure for the failed report");
      }
    }
  }

  private Path tempDirectory() throws IOException {
    Path directory = Files.createTempDirectory("testng-report-path-");
    temporaryDirectories.add(directory);
    return directory;
  }

  @AfterClass(alwaysRun = true)
  public void deleteTemporaryDirectories() throws IOException {
    for (Path directory : temporaryDirectories) {
      Files.walkFileTree(
          directory,
          new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes)
                throws IOException {
              Files.delete(file);
              return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path visited, IOException failure)
                throws IOException {
              if (failure != null) {
                throw failure;
              }
              Files.delete(visited);
              return FileVisitResult.CONTINUE;
            }
          });
    }
  }
}
