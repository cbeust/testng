package org.testng.internal;

import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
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
   * Compares two methods of one {@code <test>} by the order of the XML file. TestNG does not sort
   * with this comparator. {@code PreserveOrderMethodInterceptor} sorts with {@link
   * #byXmlOrder(List)}, which follows the rules of {@link Comparator}.
   *
   * <ul>
   *   <li>Methods of different classes follow the index of their {@code <class>} tags.
   *   <li>Methods of one class follow the index of their {@code <include>} tags. A method follows
   *       the tag with its name. With no such tag, it follows the first tag that selects it as a
   *       regular expression. A method that no tag selects compares as equal to the other methods
   *       of its class.
   *   <li>A method of a class with no {@code <class>} tag, for example a class that a
   *       {@code @Factory} created, comes after the others.
   *   <li>Methods of different {@code <test>} tags compare as equal.
   * </ul>
   *
   * <p>This comparator compares two methods only, so it breaks the rules of {@link Comparator} in
   * these cases:
   *
   * <ul>
   *   <li>A class has methods that an {@code <include>} tag selects and methods that no tag
   *       selects. A {@code dependsOnGroups} value can add such a method to the run.
   *   <li>Two classes have the same index, and the {@code <include>} tags of one of them have
   *       different indices. An {@code XmlClass} that the Java API creates without an index has
   *       index zero, and the classes of a {@code <package>} start at zero too.
   *   <li>The methods belong to more than one {@code <test>} tag.
   * </ul>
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
      };

  /** The key of the methods whose test class has no {@code XmlTest}, in {@link #byXmlOrder}. */
  private static final Object NO_XML_TEST = new Object();

  /**
   * Returns a comparator that sorts {@code methods} in the order of the XML file. {@code
   * PreserveOrderMethodInterceptor} sorts the methods of each {@code <test>} with it.
   *
   * <ul>
   *   <li>Methods of different classes follow the index of their {@code <class>} tags. Classes with
   *       the same index keep the order of their first method in {@code methods}. An {@code
   *       XmlClass} that the Java API creates without an index has index zero, and the classes of a
   *       {@code <package>} start at zero too.
   *   <li>Methods of one class follow the index of their {@code <include>} tags. A method follows
   *       the tag with its name. With no such tag, it follows the first tag that selects it as a
   *       regular expression. A method that no tag selects, for example a method that a {@code
   *       dependsOnGroups} value adds to the run, comes after the methods that the tags select.
   *   <li>Methods of a class with no {@code <class>} tag, for example a class that a
   *       {@code @Factory} created, come after the others.
   *   <li>Methods of different {@code <test>} tags keep the order of their first method in {@code
   *       methods}. Two {@code XmlTest} objects are two tags, even when they have the same name.
   * </ul>
   *
   * <p>A stable sort, such as {@link List#sort(Comparator)}, keeps the methods that this order does
   * not separate in their order in {@code methods}. The comparator follows the rules of {@link
   * Comparator}. It looks up the tags of each method once, when this method creates it, so it
   * compares only the methods of {@code methods}.
   *
   * @param methods the methods to sort.
   * @return a comparator for the methods of {@code methods}.
   */
  public static Comparator<IMethodInstance> byXmlOrder(List<? extends IMethodInstance> methods) {
    // The key of a method: the order of its <test>, 1 when its class has no <class> tag, the index
    // of the <class> tag, the order of the class among the classes with that index, and the
    // position of its <include> tag.
    IdentityHashMap<Object, Integer> tests = new IdentityHashMap<>();
    Map<String, Integer> classes = new HashMap<>();
    IdentityHashMap<IMethodInstance, int[]> keys = new IdentityHashMap<>();
    for (IMethodInstance each : methods) {
      ITestClass testClass = Utils.requireTestClassOf(each.getMethod());
      XmlTest xmlTest = testClass.getXmlTest();
      // By identity: two <test> tags can have the same name, and XmlTest.equals compares contents.
      Object testKey = xmlTest == null ? NO_XML_TEST : xmlTest;
      Integer test = tests.get(testKey);
      if (test == null) {
        test = tests.size();
        tests.put(testKey, test);
      }
      XmlClass xmlClass = testClass.getXmlClass();
      // All the classes with no <class> tag of one <test> share one key, so they keep their order.
      String className = test + ":" + (xmlClass == null ? "" : "class " + xmlClass.getName());
      Integer order = classes.get(className);
      if (order == null) {
        order = classes.size();
        classes.put(className, order);
      }
      int[] key =
          xmlClass == null
              ? new int[] {test, 1, 0, order, 0}
              : new int[] {
                test,
                0,
                xmlClass.getIndex(),
                order,
                includePosition(xmlClass.getIncludedMethods(), each.getMethod().getMethodName())
              };
      keys.put(each, key);
    }
    return (o1, o2) -> Arrays.compare(keyOf(keys, o1), keyOf(keys, o2));
  }

  private static int[] keyOf(IdentityHashMap<IMethodInstance, int[]> keys, IMethodInstance method) {
    int[] key = keys.get(method);
    if (key == null) {
      throw new IllegalArgumentException(
          method + " is not one of the methods that this comparator was created for");
    }
    return key;
  }

  /**
   * Returns the index of the {@code <include>} tag that selects the method, 0 when the class has no
   * {@code <include>} tag, or {@link Integer#MAX_VALUE} when no tag selects the method.
   */
  private static int includePosition(List<XmlInclude> includedMethods, String methodName) {
    if (includedMethods.isEmpty()) {
      return 0;
    }
    XmlInclude include = findXmlInclude(includedMethods, methodName);
    return include == null ? Integer.MAX_VALUE : include.getIndex();
  }

  /**
   * Returns the {@code <include>} tag with the name of the method. With no such tag, returns the
   * first tag that selects the method as a regular expression, or {@code null} when no tag selects
   * it. {@code TestClass} also gives the tag with the name of the method precedence.
   */
  private static @Nullable XmlInclude findXmlInclude(
      List<XmlInclude> includedMethods, String methodName) {
    for (XmlInclude xi : includedMethods) {
      if (xi.getName().equals(methodName)) {
        return xi;
      }
    }
    for (XmlInclude xi : includedMethods) {
      if (XmlMethodSelector.selects(xi.getName(), methodName)) {
        return xi;
      }
    }
    return null;
  }
}
