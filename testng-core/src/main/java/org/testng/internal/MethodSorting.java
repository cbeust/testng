package org.testng.internal;

import java.util.Arrays;
import java.util.Comparator;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.testng.IFactoryInstance;
import org.testng.ITestNGMethod;

/**
 * The orders in which TestNG can sort the test methods.
 *
 * <p>The system property {@code testng.order} selects one, with the value {@code methods}, {@code
 * instances} or {@code none}. The case of the value does not matter. Any other value, or no value,
 * selects {@link #INSTANCES}.
 */
public enum MethodSorting implements Comparator<ITestNGMethod> {
  /** Sorts by the name of the method. */
  METHOD_NAMES("methods") {
    @Override
    public int compare(ITestNGMethod o1, ITestNGMethod o2) {
      String n1 = o1.getMethodName();
      String n2 = o2.getMethodName();
      return n1.compareTo(n2);
    }

    @Override
    public String toString() {
      return "Method_Names";
    }
  },
  /**
   * Sorts by these keys, in this order:
   *
   * <ol>
   *   <li>the priority.
   *   <li>the name of the class.
   *   <li>the name of the method.
   *   <li>the text of the method.
   *   <li>the factory parameters.
   *   <li>the instance.
   * </ol>
   */
  INSTANCES("instances") {
    @Override
    public int compare(ITestNGMethod o1, ITestNGMethod o2) {
      return BY_INSTANCE.compare(o1, o2);
    }

    @Override
    public String toString() {
      return "Instance_Names";
    }
  },
  /** Keeps the order. Each comparison returns 0. */
  NONE("none") {
    // The Comparator interface sets the parameters, and NONE does not read them.
    @Override
    @SuppressWarnings("unused")
    public int compare(ITestNGMethod o1, ITestNGMethod o2) {
      return 0;
    }

    @Override
    public String toString() {
      return "No_Sorting";
    }
  };

  /**
   * Sorts by priority, the lowest first. Each order that uses the priority compares it first.
   *
   * <p>{@link org.testng.internal.MethodHelper#collectAndOrderMethods} also puts it in front of the
   * order that it uses for configuration methods. So the priority of a configuration method counts
   * with {@link #METHOD_NAMES} and {@link #NONE} too.
   */
  static final Comparator<ITestNGMethod> BY_PRIORITY =
      Comparator.comparingInt(ITestNGMethod::getPriority);

  /**
   * The order of {@link #INSTANCES}. It is built once, and not at each comparison, because each
   * step of a comparator chain creates an object.
   *
   * <p>The field is on the enum, and not in the body of {@code INSTANCES}. The body of a constant
   * is an anonymous class, and an anonymous class cannot hold a static member before Java 16. The
   * constants are initialized before this field. That does not matter, because only {@link
   * #compare(ITestNGMethod, ITestNGMethod)} reads it.
   */
  private static final Comparator<ITestNGMethod> BY_INSTANCE =
      BY_PRIORITY
          .thenComparing(method -> method.getRealClass().getName())
          .thenComparing(ITestNGMethod::getMethodName)
          .thenComparing(Object::toString)
          .thenComparing(
              method ->
                  method
                      .getFactoryInstance()
                      .map(IFactoryInstance::getParameters)
                      .map(Arrays::toString)
                      .orElse(""))
          .thenComparing(MethodSorting::objectEquality);

  private static int objectEquality(ITestNGMethod a, ITestNGMethod b) {
    // Use the instance id of the method, not its instance. So the sort does not create a lazy
    // @Factory instance.
    Object one = IInstanceIdentity.getInstanceId(a);
    Object two = IInstanceIdentity.getInstanceId(b);
    // getInstanceId returns a UUID for an IInstanceIdentity method that has an instance. For any
    // other method, it returns NO_INSTANCE or the method itself. So check the type of the result,
    // not the type of the method.
    if (one instanceof UUID && two instanceof UUID) {
      return ((UUID) one).compareTo((UUID) two);
    }
    return Integer.compare(Objects.hashCode(one), Objects.hashCode(two));
  }

  MethodSorting(String value) {
    this.value = value;
  }

  private final String value;

  /**
   * Returns the order that the system property {@code testng.order} selects.
   *
   * @return the order.
   */
  public static Comparator<ITestNGMethod> basedOn() {
    String text = RuntimeBehavior.orderMethodsBasedOn();
    return MethodSorting.parse(text);
  }

  private static MethodSorting parse(String input) {
    String text = Optional.ofNullable(input).orElse("");
    return Arrays.stream(values())
        .filter(it -> it.value.equalsIgnoreCase(text))
        .findFirst()
        .orElse(INSTANCES);
  }
}
