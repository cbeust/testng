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
   *   <li>A method follows the {@code <class>} tag and the {@code <include>} tag that {@code
   *       TestClass} scheduled it with. So a method of a class with more than one {@code <class>}
   *       tag follows the tag that selects it, and a method that two {@code <include>} tags name
   *       runs once for each of them, in the order of each tag. A method that {@code TestClass} did
   *       not schedule, or that another implementation of {@link ITestNGMethod} gives, follows
   *       {@link ITestClass#getXmlClass()}, the last {@code <class>} tag of its class.
   *   <li>Methods of a class with no {@code <class>} tag, for example a class that a
   *       {@code @Factory} created, come after the others.
   *   <li>Methods of different {@code <test>} tags keep the order of their first method in {@code
   *       methods}. Two {@code XmlTest} objects are two tags, even when they have the same name.
   *       The methods of the classes with no {@code XmlTest} form one more block.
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
      ITestNGMethod method = each.getMethod();
      // The tags that TestClass scheduled the method with. A class can have more than one <class>
      // tag, and ITestClass.getXmlClass() gives only the last one.
      XmlClass xmlClass = null;
      XmlInclude xmlInclude = null;
      if (method instanceof BaseTestMethod) {
        xmlClass = ((BaseTestMethod) method).getXmlClass();
        xmlInclude = ((BaseTestMethod) method).getXmlInclude();
      }
      if (xmlClass == null) {
        // Another implementation of ITestNGMethod, or a method that TestClass did not schedule.
        xmlClass = testClass.getXmlClass();
      }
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
                // A repeated <include> schedules the method once for each tag.
                xmlInclude != null
                    ? xmlInclude.getIndex()
                    : includePosition(xmlClass.getIncludedMethods(), method.getMethodName())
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
