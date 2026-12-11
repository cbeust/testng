package org.testng.reporters;

import java.text.CharacterIterator;
import java.text.StringCharacterIterator;
import java.util.Map.Entry;
import java.util.Optional;
import java.util.Properties;
import org.jspecify.annotations.Nullable;

/**
 * Static helpers for XML.
 *
 * @author Cedric Beust Jul 21, 2003
 */
public final class XMLUtils {

  /** Platform specific end of line */
  private static final String EOL = RuntimeBehavior.getDefaultLineSeparator();

  private XMLUtils() {
    // Hide constructor
  }

  /**
   * Generate tag. An opening and closing tag will be generated even if value is null.
   *
   * @param indent indent
   * @param name name of the tag
   * @param content content for this tag (or null)
   * @param attributes tag attributes (or null)
   * @return The String value of the generated tag
   */
  public static String xml(
      String indent, String name, @Nullable String content, @Nullable Properties attributes) {
    IBuffer result = Buffer.create();
    xmlOpen(result, indent, name, attributes, true /* no newline */);
    if (content != null) {
      result.append(content);
    }
    xmlClose(result, "", name, XMLUtils.extractComment(name, attributes));

    return result.toString();
  }

  public static @Nullable String extractComment(
      @Nullable String tag, @Nullable Properties properties) {
    if (properties == null || "span".equals(tag)) {
      return null;
    }

    String[] attributes = new String[] {"id", "name", "class"};
    for (String a : attributes) {
      String comment = properties.getProperty(a);
      if (comment != null) {
        return " <!-- " + comment.replaceAll("[-]{2,}", "-") + " -->";
      }
    }

    return null;
  }

  public static void xmlOptional(
      IBuffer result, String sp, String elementName, Boolean value, Properties attributes) {
    if (null != value) {
      xmlRequired(result, sp, elementName, value.toString(), attributes);
    }
  }

  public static void xmlOptional(
      IBuffer result,
      String sp,
      String elementName,
      @Nullable String value,
      @Nullable Properties attributes) {
    if (null != value) {
      xmlRequired(result, sp, elementName, value, attributes);
    }
  }

  public static void xmlRequired(
      IBuffer result,
      String sp,
      String elementName,
      @Nullable String value,
      @Nullable Properties attributes) {
    result.append(xml(sp, elementName, value, attributes));
  }

  public static void xmlOpen(
      IBuffer result, String indent, String tag, @Nullable Properties attributes) {
    xmlOpen(result, indent, tag, attributes, false /* no newline */);
  }

  /**
   * Appends the attributes to result. The attributes are added on a single line as: key1="value1"
   * key2="value2" ... (a space is added before the first key)
   *
   * @param result the buffer to append attributes to.
   * @param attributes the attributes to append (may be null).
   */
  public static void appendAttributes(IBuffer result, @Nullable Properties attributes) {
    if (null != attributes) {
      for (Object element : attributes.entrySet()) {
        Entry entry = (Entry) element;
        String key = entry.getKey().toString();
        String value = escape(entry.getValue().toString());
        result.append(" ").append(key).append("=\"").append(value).append("\"");
      }
    }
  }

  public static void xmlOpen(
      IBuffer result,
      String indent,
      String tag,
      @Nullable Properties attributes,
      boolean noNewLine) {
    result.append(indent).append("<").append(tag);
    appendAttributes(result, attributes);
    result.append(">");
    if (!noNewLine) {
      result.append(EOL);
    }
  }

  public static void xmlClose(IBuffer result, String indent, String tag, @Nullable String comment) {
    result
        .append(indent)
        .append("</")
        .append(tag)
        .append(">")
        .append(Optional.ofNullable(comment).orElse(""))
        .append(EOL);
  }

  /**
   * Escapes the five characters that cannot appear literally in an XML attribute value, and writes
   * tab, line feed and carriage return as character references. A parser reads each of those three
   * as a space when it finds it as is in an attribute value, so a value that spans lines would come
   * back on one line.
   *
   * @param input the text to escape; must not be null. Until TestNG 7.13 a null input was answered
   *     with null, a contract no caller in TestNG ever used.
   * @return the escaped text, never null
   */
  public static String escape(String input) {
    StringBuilder result = new StringBuilder();
    StringCharacterIterator iterator = new StringCharacterIterator(input);
    char character = iterator.current();
    while (character != CharacterIterator.DONE) {
      if (character == '<') {
        result.append("&lt;");
      } else if (character == '>') {
        result.append("&gt;");
      } else if (character == '\"') {
        result.append("&quot;");
      } else if (character == '\'') {
        result.append("&#039;");
      } else if (character == '&') {
        result.append("&amp;");
      } else if (character == '\t') {
        result.append("&#9;");
      } else if (character == '\n') {
        result.append("&#10;");
      } else if (character == '\r') {
        result.append("&#13;");
      } else {
        result.append(character);
      }
      character = iterator.next();
    }
    return result.toString();
  }
}
