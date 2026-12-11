package org.testng.reporters;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.xml.parsers.DocumentBuilderFactory;
import org.testng.TestNG;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import test.SimpleBaseTest;
import test.TestHelper;

/**
 * The {@code time} attributes of a JUnit report are numbers that other tools parse, so they are
 * written with ASCII digits whatever the default locale is.
 */
public class JUnitReportTimeTest extends SimpleBaseTest {

  @DataProvider(name = "localesWithOtherDigits")
  public Object[][] localesWithOtherDigits() {
    return new Object[][] {{"ar-EG"}, {"fa-IR"}, {"bn-BD"}};
  }

  @Test(dataProvider = "localesWithOtherDigits")
  public void junitReportReporterWritesTheTimesWithAsciiDigits(String languageTag)
      throws Exception {
    Locale previousDisplay = Locale.getDefault(Locale.Category.DISPLAY);
    Locale previousFormat = Locale.getDefault(Locale.Category.FORMAT);
    Locale previous = Locale.getDefault();
    File report;
    try {
      Locale.setDefault(Locale.forLanguageTag(languageTag));
      Path outputDir = TestHelper.createRandomDirectory();
      TestNG tng = create(outputDir, PassingSample.class);
      tng.addListener(new JUnitReportReporter());
      tng.run();
      report =
          outputDir
              .resolve("junitreports")
              .resolve("TEST-" + PassingSample.class.getName() + ".xml")
              .toFile();
    } finally {
      Locale.setDefault(previous);
      Locale.setDefault(Locale.Category.DISPLAY, previousDisplay);
      Locale.setDefault(Locale.Category.FORMAT, previousFormat);
    }

    assertThat(timeAttributes(report))
        .hasSize(2)
        .allSatisfy(time -> assertThat(time).matches("[0-9]+\\.[0-9]{3}"));
  }

  public static class PassingSample {
    @Test
    public void ok() {}
  }

  /** The time of the test suite, then the time of each test case. */
  private static List<String> timeAttributes(File report) throws Exception {
    Document document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(report);
    List<String> times = new ArrayList<>();
    times.add(document.getDocumentElement().getAttribute(XMLConstants.ATTR_TIME));
    NodeList testCases = document.getElementsByTagName(XMLConstants.TESTCASE);
    for (int i = 0; i < testCases.getLength(); i++) {
      times.add(((Element) testCases.item(i)).getAttribute(XMLConstants.ATTR_TIME));
    }
    return times;
  }
}
