package org.testng.internal;

import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import org.jspecify.annotations.Nullable;
import org.testng.IMethodInstance;
import org.testng.ITestClass;
import org.testng.ITestNGMethod;
import org.testng.collections.Objects;
import org.testng.xml.XmlClass;
import org.testng.xml.XmlInclude;
import org.testng.xml.XmlTest;

/**
 * A test method, as a method interceptor sees it. It gives the method and the instance that TestNG
 * calls the method on.
 */
public class MethodInstance implements IMethodInstance {
  private final ITestNGMethod m_method;

  /**
   * Wraps {@code method}. {@link #getInstance()} gives the instance of {@code method}.
   *
   * @param method the test method.
   */
  public MethodInstance(ITestNGMethod method) {
    m_method = method;
  }

  @Override
  public ITestNGMethod getMethod() {
    return m_method;
  }

  @Override
  public @Nullable Object getInstance() {
    return m_method.getInstance();
  }

  @Override
  public String toString() {
    return Objects.toStringHelper(getClass())
        .add("method", m_method)
        .add("instance", getInstance())
        .toString();
  }

  /**
   * Sorts the methods of one {@code <test>} in the order of the XML file.
   *
   * <ul>
   *   <li>Methods of different classes follow the order of their {@code <class>} tags.
   *   <li>Methods of one class follow the order of their {@code <include>} tags. A method with no
   *       {@code <include>} tag of its own name compares as equal to the others. A method that a
   *       regular expression in an {@code <include>} tag selects is such a method. Such a method
   *       breaks the rules of {@link Comparator} (GITHUB-3676).
   *   <li>A method of a class with no {@code <class>} tag, for example a class that a
   *       {@code @Factory} created, comes after the others.
   * </ul>
   *
   * <p>Methods of different {@code <test>} tags compare as equal. When one list holds the methods
   * of more than one {@code <test>} tag, that also breaks the rules of {@link Comparator}.
   */
  public static final Comparator<IMethodInstance> SORT_BY_INDEX =
      new Comparator<>() {
        @Override
        public int compare(IMethodInstance o1, IMethodInstance o2) {
          ITestClass testClass1 = Utils.requireTestClassOf(o1.getMethod());
          ITestClass testClass2 = Utils.requireTestClassOf(o2.getMethod());
          XmlTest test1 = testClass1.getXmlTest();
          XmlTest test2 = testClass2.getXmlTest();

          // Methods of different <test> tags cannot be compared. A method that a @Factory created
          // has no <test> tag of its own, and the same rule applies to it.
          String testName1 = test1 == null ? null : test1.getName();
          String testName2 = test2 == null ? null : test2.getName();
          if (!java.util.Objects.equals(testName1, testName2)) {
            return 0;
          }

          int result = 0;

          // Compare the methods of one class by the index of their <include> tags. Compare the
          // methods of different classes by the index of their <class> tags.
          XmlClass class1 = testClass1.getXmlClass();
          XmlClass class2 = testClass2.getXmlClass();

          // A class that a @Factory created has no <class> tag.
          if (class1 == null || class2 == null) {
            if (class1 != null) {
              return -1;
            }
            if (class2 != null) {
              return 1;
            }
            return 0;
          }

          if (!class1.getName().equals(class2.getName())) {
            int index1 = class1.getIndex();
            int index2 = class2.getIndex();
            result = index1 - index2;
          } else {
            XmlInclude include1 =
                findXmlInclude(class1.getIncludedMethods(), o1.getMethod().getMethodName());
            XmlInclude include2 =
                findXmlInclude(class2.getIncludedMethods(), o2.getMethod().getMethodName());
            if (include1 != null && include2 != null) {
              result = include1.getIndex() - include2.getIndex();
            }
          }

          return result;
        }

        private @Nullable XmlInclude findXmlInclude(
            List<XmlInclude> includedMethods, String methodName) {
          for (XmlInclude xi : includedMethods) {
            if (xi.getName().equals(methodName)) {
              return xi;
            }
          }
          // A method that only a regular expression selects follows the first tag that selects
          // it. TestClass.selects reads the tags the same way.
          for (XmlInclude xi : includedMethods) {
            if (selects(xi, methodName)) {
              return xi;
            }
          }
          return null;
        }

        private boolean selects(XmlInclude include, String methodName) {
          try {
            return Pattern.compile(XmlMethodSelector.asRegexp(include.getName()))
                .matcher(methodName)
                .matches();
          } catch (PatternSyntaxException e) {
            // A name that is not a valid regular expression selects no method here.
            return false;
          }
        }
      };
}
