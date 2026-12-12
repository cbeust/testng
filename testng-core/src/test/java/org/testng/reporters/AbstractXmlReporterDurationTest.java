package org.testng.reporters;

import static org.assertj.core.api.Assertions.assertThat;

import java.text.SimpleDateFormat;
import java.time.Instant;
import java.util.Locale;
import java.util.Properties;
import org.testng.annotations.Test;
import org.testng.internal.RuntimeBehavior;

/**
 * What {@code started-at}, {@code finished-at} and {@code duration-ms} are computed from in
 * testng-results.xml. Nothing covered it, and the three attributes are the only reason the reporter
 * reads a test context's timestamps at all.
 */
public class AbstractXmlReporterDurationTest {

  private static final long START_MILLIS = 1_700_000_000_000L;
  private static final long END_MILLIS = START_MILLIS + 1_234L;

  @Test
  public void theDurationIsTheEndMinusTheStartInMilliseconds() {
    assertThat(durationAttributes().getProperty(XMLReporterConfig.ATTR_DURATION_MS))
        .isEqualTo("1234");
  }

  @Test
  public void theTimestampsAreTheStartAndTheEndInTheConfiguredFormat() {
    XMLReporterConfig config = new XMLReporterConfig();
    Properties attributes = durationAttributes();
    SimpleDateFormat format = new SimpleDateFormat(config.getTimestampFormat(), Locale.ENGLISH);
    format.setTimeZone(RuntimeBehavior.getTimeZone());

    assertThat(attributes.getProperty(XMLReporterConfig.ATTR_STARTED_AT))
        .isEqualTo(format.format(START_MILLIS));
    assertThat(attributes.getProperty(XMLReporterConfig.ATTR_FINISHED_AT))
        .isEqualTo(format.format(END_MILLIS));
  }

  /** A test that started and never ended is reported as lasting no time, not as a negative one. */
  @Test
  public void aRunThatEndedWhereItStartedLastsNoTime() {
    Properties attributes = new Properties();
    AbstractXmlReporter.setDurationAttributes(
        new XMLReporterConfig(),
        attributes,
        Instant.ofEpochMilli(START_MILLIS),
        Instant.ofEpochMilli(START_MILLIS));

    assertThat(attributes.getProperty(XMLReporterConfig.ATTR_DURATION_MS)).isEqualTo("0");
  }

  private static Properties durationAttributes() {
    Properties attributes = new Properties();
    AbstractXmlReporter.setDurationAttributes(
        new XMLReporterConfig(),
        attributes,
        Instant.ofEpochMilli(START_MILLIS),
        Instant.ofEpochMilli(END_MILLIS));
    return attributes;
  }
}
