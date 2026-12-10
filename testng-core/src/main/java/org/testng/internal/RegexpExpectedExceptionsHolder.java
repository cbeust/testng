package org.testng.internal;

import java.util.regex.Pattern;
import org.testng.IExpectedExceptionsHolder;
import org.testng.ITestNGMethod;
import org.testng.annotations.ITestAnnotation;
import org.testng.internal.annotations.IAnnotationFinder;

/**
 * Checks the message of an expected exception against the {@code expectedExceptionsMessageRegExp}
 * value of the {@code @Test} annotation of a method.
 *
 * @author cbeust
 */
public class RegexpExpectedExceptionsHolder implements IExpectedExceptionsHolder {
  /** The default regular expression. It matches each message, also a {@code null} message. */
  public static final String DEFAULT_REGEXP = ".*";

  private final IAnnotationFinder finder;
  private final ITestNGMethod method;

  /**
   * Creates the holder. It reads the {@code @Test} annotation each time that it needs the regular
   * expression.
   *
   * @param finder the annotation finder that reads the {@code @Test} annotation.
   * @param method the test method.
   */
  public RegexpExpectedExceptionsHolder(IAnnotationFinder finder, ITestNGMethod method) {
    this.finder = finder;
    this.method = method;
  }

  /**
   * Tells if the message of {@code ite} matches the regular expression.
   *
   * <ul>
   *   <li>With the default {@code .*}, each message matches, also a {@code null} message.
   *   <li>With another regular expression, a {@code null} message does not match.
   *   <li>Otherwise the regular expression must match the whole message. A dot also matches a line
   *       end.
   * </ul>
   */
  @Override
  public boolean isThrowableMatching(Throwable ite) {
    String messageRegExp = getRegExp();

    if (DEFAULT_REGEXP.equals(messageRegExp)) {
      return true;
    }

    final String message = ite.getMessage();
    return message != null
        && Pattern.compile(messageRegExp, Pattern.DOTALL).matcher(message).matches();
  }

  @Override
  public String getWrongExceptionMessage(Throwable ite) {
    return "The exception was thrown with the wrong message:"
        + " expected \""
        + getRegExp()
        + "\""
        + " but got \""
        + ite.getMessage()
        + "\"";
  }

  private String getRegExp() {
    ITestAnnotation testAnnotation = finder.findAnnotation(method, ITestAnnotation.class);
    if (testAnnotation != null) {
      return testAnnotation.getExpectedExceptionsMessageRegExp();
    }

    return DEFAULT_REGEXP;
  }
}
