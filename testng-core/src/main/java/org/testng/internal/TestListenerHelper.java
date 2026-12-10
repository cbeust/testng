package org.testng.internal;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.testng.IClass;
import org.testng.IConfigurationListener;
import org.testng.ITestContext;
import org.testng.ITestListener;
import org.testng.ITestNGListener;
import org.testng.ITestNGListenerFactory;
import org.testng.ITestNGMethod;
import org.testng.ITestObjectFactory;
import org.testng.ITestResult;
import org.testng.ListenerComparator;
import org.testng.TestNGException;
import org.testng.annotations.IListenersAnnotation;
import org.testng.internal.annotations.IAnnotationFinder;

/** Calls the test and configuration listeners, and finds the listeners of a test class. */
public final class TestListenerHelper {
  private TestListenerHelper() {
    // A class of static methods only. Nobody creates an instance.
  }

  /**
   * Tells the configuration listeners that a configuration method starts.
   *
   * <p>{@code internal} comes first, and gets only {@code beforeConfiguration(tr)}. Then each
   * listener of {@code listeners}, in the order of {@link ListenerOrderDeterminer#order}, gets both
   * forms of {@code beforeConfiguration}.
   *
   * @param tr the result of the configuration method.
   * @param tm the test method that the configuration method runs for, or {@code null}.
   * @param listeners the configuration listeners.
   * @param internal the listener of TestNG itself.
   * @param comparator the order of the listeners, or {@code null}.
   * @throws ListenerInvocationException when {@code beforeConfiguration(tr, tm)} throws. An
   *     exception from a class in an {@code org.gradle.internal} package is ignored.
   */
  public static void runPreConfigurationListeners(
      ITestResult tr,
      @Nullable ITestNGMethod tm,
      List<IConfigurationListener> listeners,
      IConfigurationListener internal,
      @Nullable ListenerComparator comparator) {
    internal.beforeConfiguration(tr);
    List<IConfigurationListener> original = ListenerOrderDeterminer.order(listeners, comparator);

    for (IConfigurationListener icl : original) {
      icl.beforeConfiguration(tr);
      try {
        icl.beforeConfiguration(tr, tm);
      } catch (Exception e) {
        ignoreInternalGradleException(e);
      }
    }
  }

  /**
   * Tells the configuration listeners how a configuration method ended. The status of {@code tr}
   * selects the listener methods: skip, failure or success.
   *
   * <p>The listeners run in the order of {@link ListenerOrderDeterminer#reversedOrder}, and {@code
   * internal} runs last. Each listener gets both forms of the listener method.
   *
   * @param tr the result of the configuration method.
   * @param tm the test method that the configuration method runs for, or {@code null}.
   * @param listeners the configuration listeners.
   * @param internal the listener of TestNG itself.
   * @param comparator the order of the listeners, or {@code null}.
   * @throws ListenerInvocationException when a form of the listener method that takes {@code tm}
   *     throws. An exception from a class in an {@code org.gradle.internal} package is ignored.
   * @throws AssertionError when the status is not skip, failure or success.
   */
  public static void runPostConfigurationListeners(
      ITestResult tr,
      @Nullable ITestNGMethod tm,
      List<IConfigurationListener> listeners,
      IConfigurationListener internal,
      @Nullable ListenerComparator comparator) {
    List<IConfigurationListener> listenersreversed =
        ListenerOrderDeterminer.reversedOrder(listeners, comparator);
    listenersreversed.add(internal);
    for (IConfigurationListener icl : listenersreversed) {
      switch (tr.getStatus()) {
        case ITestResult.SKIP:
          icl.onConfigurationSkip(tr);
          try {
            icl.onConfigurationSkip(tr, tm);
          } catch (Exception e) {
            ignoreInternalGradleException(e);
          }
          break;
        case ITestResult.FAILURE:
          icl.onConfigurationFailure(tr);
          try {
            icl.onConfigurationFailure(tr, tm);
          } catch (Exception e) {
            ignoreInternalGradleException(e);
          }
          break;
        case ITestResult.SUCCESS:
          icl.onConfigurationSuccess(tr);
          try {
            icl.onConfigurationSuccess(tr, tm);
          } catch (Exception e) {
            ignoreInternalGradleException(e);
          }
          break;
        default:
          throw new AssertionError("Unexpected value: " + tr.getStatus());
      }
    }
  }

  // Gradle, which builds TestNG, can use an older TestNG. That version does not know the listener
  // methods that take the test method, so a call to one of them can throw from Gradle code. Without
  // this check, that exception breaks the build of TestNG.
  private static void ignoreInternalGradleException(Exception e) {
    if (!e.getClass().getPackage().getName().startsWith("org.gradle.internal")) {
      throw new ListenerInvocationException(e);
    }
  }

  /**
   * Calls the method of each listener that matches the status of {@code tr}, in the order of the
   * list. A failure from a timeout calls {@code onTestFailedWithTimeout}.
   *
   * @param tr the test result to give to each listener.
   * @param listeners the test listeners.
   * @throws AssertionError when the status has no listener method, for example {@code CREATED}.
   */
  public static void runTestListeners(ITestResult tr, List<ITestListener> listeners) {
    for (ITestListener itl : listeners) {
      switch (tr.getStatus()) {
        case ITestResult.SKIP:
          itl.onTestSkipped(tr);
          break;
        case ITestResult.SUCCESS_PERCENTAGE_FAILURE:
          itl.onTestFailedButWithinSuccessPercentage(tr);
          break;
        case ITestResult.FAILURE:
          if (ITestResult.wasFailureDueToTimeout(tr)) {
            itl.onTestFailedWithTimeout(tr);
          } else {
            itl.onTestFailure(tr);
          }
          break;
        case ITestResult.SUCCESS:
          itl.onTestSuccess(tr);
          break;
        case ITestResult.STARTED:
          itl.onTestStart(tr);
          break;
        default:
          throw new AssertionError("Unknown status: " + tr.getStatus());
      }
    }
  }

  /**
   * Finds the listener classes that {@code @Listeners} annotations name. It reads {@code cls}, its
   * superclasses, and the interfaces that they implement.
   *
   * @param cls the test class.
   * @param finder the annotation finder.
   * @return the listener classes, each one once, and the listener factory class, if any.
   * @throws TestNGException when two different listener factory classes are found.
   */
  public static ListenerHolder findAllListeners(Class<?> cls, IAnnotationFinder finder) {
    ListenerHolder result = new ListenerHolder();

    while (cls != Object.class) {
      List<IListenersAnnotation> annotations =
          finder.findInheritedAnnotations(cls, IListenersAnnotation.class);
      Optional.ofNullable(finder.findAnnotation(cls, IListenersAnnotation.class))
          .ifPresent(annotations::add);

      annotations.stream().flatMap(it -> Arrays.stream(it.getValue())).forEach(result::addListener);
      cls = cls.getSuperclass();
    }
    return result;
  }

  /**
   * Returns the listener factory of a test class.
   *
   * <p>It uses an instance of {@code factoryClass} that the class finder already has. Without one,
   * it creates a new instance with {@code objectFactory}.
   *
   * @param objectFactory creates the factory when the class finder has no instance.
   * @param finder the class finder, or {@code null}.
   * @param factoryClass the class of the listener factory.
   * @param context the test context, for a {@link DefaultListenerFactory}.
   * @return the listener factory, or {@code null} when {@code factoryClass} is {@code null}.
   * @throws TestNGException when the factory cannot be created.
   * @deprecated since 7.10.0.
   */
  @Deprecated
  public static @Nullable ITestNGListenerFactory createListenerFactory(
      ITestObjectFactory objectFactory,
      TestNGClassFinder finder,
      Class<? extends ITestNGListenerFactory> factoryClass,
      ITestContext context) {
    ITestNGListenerFactory listenerFactory = null;
    try {
      if (finder != null) {
        IClass ic = finder.getIClass(factoryClass);
        IObject.IdentifiableObject[] created = IObject.objects(ic, false);
        if (created.length != 0) {
          listenerFactory = (ITestNGListenerFactory) created[0].getInstance();
        }
      }
      if (listenerFactory == null) {
        if (DefaultListenerFactory.class.equals(factoryClass)) {
          listenerFactory = new DefaultListenerFactory(objectFactory, context);
        } else {
          listenerFactory = factoryClass != null ? objectFactory.newInstance(factoryClass) : null;
        }
      }
      return listenerFactory;
    } catch (Exception ex) {
      throw new TestNGException("Couldn't instantiate the ITestNGListenerFactory: " + ex, ex);
    }
  }

  /** The listener classes of a test class, and its listener factory class. */
  public static class ListenerHolder {
    private final List<Class<? extends ITestNGListener>> listenerClasses = new ArrayList<>();
    private @Nullable Class<? extends ITestNGListenerFactory> listenerFactoryClass;

    /**
     * Adds {@code c}, unless the holder has it already. A class that implements {@link
     * ITestNGListenerFactory} also becomes the listener factory class.
     *
     * @param c the listener class.
     * @throws TestNGException when the holder already has a different listener factory class.
     */
    @SuppressWarnings("unchecked")
    public void addListener(Class<? extends ITestNGListener> c) {
      // A subclass gets the @Listeners annotation of its superclass too, so a class can come more
      // than once. Add it only once.
      if (!listenerClasses.contains(c)) {
        listenerClasses.add(c);
      }
      if (ITestNGListenerFactory.class.isAssignableFrom(c)) {
        setListenerFactoryClass((Class<? extends ITestNGListenerFactory>) c);
      }
    }

    private void setListenerFactoryClass(Class<? extends ITestNGListenerFactory> c) {
      if (c.equals(listenerFactoryClass)) {
        return;
      }
      if (listenerFactoryClass != null) {
        // TestNG can use only one listener factory. For example, with MyFactory known already, a
        // second class YourFactory is an error.
        throw new TestNGException(
            "Found more than one class implementing ITestNGListenerFactory:"
                + c
                + " and "
                + listenerFactoryClass);
      }
      listenerFactoryClass = c;
    }

    /**
     * Returns the listener classes, in the order in which they were added.
     *
     * @return the list itself, not a copy.
     */
    public List<Class<? extends ITestNGListener>> getListenerClasses() {
      return listenerClasses;
    }

    /**
     * Returns the listener factory class.
     *
     * @return the class, or {@code null} when no listener class is a listener factory.
     */
    public @Nullable Class<? extends ITestNGListenerFactory> getListenerFactoryClass() {
      return listenerFactoryClass;
    }
  }

  /** Wraps an exception that a configuration listener throws. */
  static class ListenerInvocationException extends RuntimeException {

    /**
     * Wraps {@code cause}.
     *
     * @param cause the exception of the listener.
     */
    public ListenerInvocationException(Throwable cause) {
      super(cause);
    }
  }
}
