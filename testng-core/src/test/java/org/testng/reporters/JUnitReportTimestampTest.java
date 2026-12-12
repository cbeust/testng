package org.testng.reporters;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.nio.file.Path;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.time.Instant;
import java.util.Locale;
import java.util.Properties;
import java.util.TimeZone;
import javax.xml.parsers.DocumentBuilderFactory;
import org.testng.TestNG;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.testng.util.TimeUtils;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import test.SimpleBaseTest;
import test.TestHelper;

/**
 * GITHUB-899: the JUnit {@code timestamp} attribute uses the configured timezone, not a GMT-only
 * formatter.
 */
public class JUnitReportTimestampTest extends SimpleBaseTest {

  private static final String TIMEZONE_PROPERTY = "testng.timezone";
  private static final String HONOLULU = "Pacific/Honolulu";
  private static final String GMT = "GMT";
  private static final long FIXED_MILLIS = 1_700_000_000_000L;

  @DataProvider
  public Object[][] reportLocales() {
    return new Object[][] {
      {"ar-EG", false}, {"fa-IR", true}, {"th-TH-u-nu-thai", false}, {"ja-JP-u-ca-japanese", true}
    };
  }

  @Test(description = "GITHUB-3727", dataProvider = "reportLocales")
  public void defaultTimestampsUseGregorianYearsAndAsciiDigits(String languageTag, boolean override)
      throws Exception {
    Locale previous = Locale.getDefault(Locale.Category.FORMAT);
    TimeZone previousDefault = TimeZone.getDefault();
    String previousZone = System.getProperty(TIMEZONE_PROPERTY);
    try {
      Locale.setDefault(Locale.Category.FORMAT, Locale.forLanguageTag(languageTag));
      TimeZone.setDefault(TimeZone.getTimeZone("GMT+05:30"));
      String zone = override ? "GMT-08:00" : "GMT+05:30";
      if (override) {
        System.setProperty(TIMEZONE_PROPERTY, zone);
      } else {
        System.clearProperty(TIMEZONE_PROPERTY);
      }

      Path output = TestHelper.createRandomDirectory();
      TestNG tng = create(output, PassingSample.class);
      tng.setDefaultSuiteName("suite");
      tng.setDefaultTestName("sample");
      tng.addListener(new JUnitXMLReporter());
      tng.addListener(new JUnitReportReporter());
      tng.addListener(new XMLReporter());
      long before = System.currentTimeMillis();
      tng.run();
      long after = System.currentTimeMillis();

      Document report = readXml(output.resolve(RuntimeBehavior.FILE_NAME).toFile());
      for (String name : new String[] {"suite", "test", "test-method"}) {
        Element element = (Element) report.getElementsByTagName(name).item(0);
        assertTimestamp(element.getAttribute("started-at"), zone, before, after);
        assertTimestamp(element.getAttribute("finished-at"), zone, before, after);
      }
      File junit = output.resolve("suite/sample.xml").toFile();
      File perClass =
          output
              .resolve("junitreports")
              .resolve("TEST-" + PassingSample.class.getName() + ".xml")
              .toFile();
      assertTimestamp(timestampAttribute(junit), zone, before, after);
      assertTimestamp(timestampAttribute(perClass), zone, before, after);

      XMLReporterConfig config = new XMLReporterConfig();
      Properties attributes = new Properties();
      Instant fixed = Instant.ofEpochMilli(FIXED_MILLIS);
      AbstractXmlReporter.setDurationAttributes(config, attributes, fixed, fixed);
      assertThat(attributes.getProperty("started-at"))
          .isEqualTo(override ? "2023-11-14T14:13:20 GMT-08:00" : "2023-11-15T03:43:20 GMT+05:30");

      String custom = "dd MMMM yyyy HH:mm:ss z";
      config.setTimestampFormat(custom);
      AbstractXmlReporter.setDurationAttributes(config, attributes, fixed, fixed);
      SimpleDateFormat local = new SimpleDateFormat(custom);
      local.setTimeZone(TimeZone.getTimeZone(zone));
      assertThat(attributes.getProperty("started-at")).isEqualTo(local.format(FIXED_MILLIS));
    } finally {
      Locale.setDefault(Locale.Category.FORMAT, previous);
      TimeZone.setDefault(previousDefault);
      restoreTimezone(previousZone);
    }
  }

  private static void assertTimestamp(String value, String zone, long before, long after)
      throws ParseException {
    long millis = parseMillis(value);
    assertThat(millis).isBetween(before - 1_000L, after + 1_000L);
    assertThat(value).isEqualTo(formatInZone(millis, zone));
  }

  @Test
  public void formattedTimeUsesTheConfiguredTimezoneRatherThanGmt() {
    String previous = System.getProperty(TIMEZONE_PROPERTY);
    TimeZone previousDefault = TimeZone.getDefault();
    try {
      // Force GMT so a fallback to TimeZone.getDefault cannot pass as Honolulu.
      TimeZone.setDefault(TimeZone.getTimeZone(GMT));
      System.setProperty(TIMEZONE_PROPERTY, HONOLULU);
      String formatted =
          TimeUtils.formatTimeInLocalOrSpecifiedTimeZone(
              FIXED_MILLIS, XMLReporterConfig.FMT_DEFAULT);

      SimpleDateFormat local = new SimpleDateFormat(XMLReporterConfig.FMT_DEFAULT);
      local.setTimeZone(TimeZone.getTimeZone(HONOLULU));
      assertThat(formatted).isEqualTo(local.format(FIXED_MILLIS));
      local.setTimeZone(TimeZone.getTimeZone(GMT));
      assertThat(formatted).isNotEqualTo(local.format(FIXED_MILLIS));
    } finally {
      TimeZone.setDefault(previousDefault);
      restoreTimezone(previous);
    }
  }

  @Test
  public void junitReportReporterWritesATimezoneAwareTimestamp() throws Exception {
    String previous = System.getProperty(TIMEZONE_PROPERTY);
    TimeZone previousDefault = TimeZone.getDefault();
    try {
      TimeZone.setDefault(TimeZone.getTimeZone(GMT));
      System.setProperty(TIMEZONE_PROPERTY, HONOLULU);
      long before = System.currentTimeMillis();
      Path outputDir = TestHelper.createRandomDirectory();
      TestNG tng = create(outputDir, PassingSample.class);
      tng.addListener(new JUnitReportReporter());
      tng.run();
      long after = System.currentTimeMillis();

      File report =
          outputDir
              .resolve("junitreports")
              .resolve("TEST-" + PassingSample.class.getName() + ".xml")
              .toFile();
      assertThat(report).exists();

      String timestamp = timestampAttribute(report);
      long parsedMillis = parseMillis(timestamp);
      assertThat(parsedMillis).isBetween(before - 1_000L, after + 1_000L);
      assertThat(timestamp).isEqualTo(formatInZone(parsedMillis, HONOLULU));
      assertThat(timestamp).isNotEqualTo(formatInZone(parsedMillis, GMT));
    } finally {
      TimeZone.setDefault(previousDefault);
      restoreTimezone(previous);
    }
  }

  public static class PassingSample {
    @Test
    public void ok() {}
  }

  private static String formatInZone(long millis, String zoneId) {
    SimpleDateFormat format = new SimpleDateFormat(XMLReporterConfig.FMT_DEFAULT, Locale.ENGLISH);
    format.setTimeZone(TimeZone.getTimeZone(zoneId));
    return format.format(millis);
  }

  @SuppressWarnings("JavaUtilDate")
  private static long parseMillis(String timestamp) throws ParseException {
    return new SimpleDateFormat(XMLReporterConfig.FMT_DEFAULT, Locale.ENGLISH)
        .parse(timestamp)
        .getTime();
  }

  private static String timestampAttribute(File report) throws Exception {
    return readXml(report).getDocumentElement().getAttribute(XMLConstants.ATTR_TIMESTAMP);
  }

  private static Document readXml(File report) throws Exception {
    return DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(report);
  }

  private static void restoreTimezone(String previous) {
    if (previous == null) {
      System.clearProperty(TIMEZONE_PROPERTY);
    } else {
      System.setProperty(TIMEZONE_PROPERTY, previous);
    }
  }
}
