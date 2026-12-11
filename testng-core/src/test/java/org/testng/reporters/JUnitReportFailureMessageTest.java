package org.testng.reporters;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.nio.file.Path;
import javax.xml.parsers.DocumentBuilderFactory;
import org.testng.TestNG;
import org.testng.annotations.Test;
import org.testng.reporters.samples.JUnitReportFailureMessageSample;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import test.SimpleBaseTest;
import test.TestHelper;

/** The failure message of a JUnit report keeps the line breaks of the exception message. */
public class JUnitReportFailureMessageTest extends SimpleBaseTest {

  @Test
  public void junitReportReporterKeepsTheLineBreaksOfTheFailureMessage() throws Exception {
    Path outputDir = TestHelper.createRandomDirectory();
    TestNG tng = create(outputDir, JUnitReportFailureMessageSample.class);
    tng.addListener(new JUnitReportReporter());
    tng.run();

    File report =
        outputDir
            .resolve("junitreports")
            .resolve("TEST-" + JUnitReportFailureMessageSample.class.getName() + ".xml")
            .toFile();
    Document document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(report);
    Element failure = (Element) document.getElementsByTagName(XMLConstants.FAILURE).item(0);

    assertThat(failure.getAttribute(XMLConstants.ATTR_MESSAGE))
        .isEqualTo(JUnitReportFailureMessageSample.MESSAGE);
  }
}
