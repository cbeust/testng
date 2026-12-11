package org.testng.internal;

import java.util.List;
import org.jspecify.annotations.Nullable;
import org.testng.EmptyDataProviderBehavior;
import org.testng.IConfigurable;
import org.testng.IConfigurationListener;
import org.testng.IExecutionListener;
import org.testng.IExecutorServiceFactory;
import org.testng.IHookable;
import org.testng.IInjectorFactory;
import org.testng.ITestNGListenerFactory;
import org.testng.ITestObjectFactory;
import org.testng.ListenerComparator;
import org.testng.internal.annotations.IAnnotationFinder;

/**
 * The settings of a TestNG run. {@link Configuration} is the implementation that TestNG uses.
 *
 * <p>The setters of {@link org.testng.TestNG} write these settings. The suite runners and the test
 * runners read them.
 */
public interface IConfiguration {
  /** Returns the finder that reads the annotations. */
  IAnnotationFinder getAnnotationFinder();

  /** Sets the finder that reads the annotations. */
  void setAnnotationFinder(IAnnotationFinder finder);

  /** Sets the factory that creates the listeners that {@code @Listeners} names. */
  void setListenerFactory(@Nullable ITestNGListenerFactory testNGListenerFactory);

  /** Returns the factory that creates the listeners, or {@code null} when none is set. */
  @Nullable
  ITestNGListenerFactory getListenerFactory();

  /** Sets the comparator that orders the listeners. */
  void setListenerComparator(@Nullable ListenerComparator comparator);

  /** Returns the comparator that orders the listeners, or {@code null} when none is set. */
  @Nullable
  ListenerComparator getListenerComparator();

  /** Returns the factory that creates the test instances, or {@code null} when none is set. */
  @Nullable
  ITestObjectFactory getObjectFactory();

  /** Sets the factory that creates the test instances. */
  void setObjectFactory(@Nullable ITestObjectFactory m_objectFactory);

  /**
   * Returns the {@link IHookable} that TestNG calls in place of each test method, or {@code null}
   * when none is set.
   */
  @Nullable
  IHookable getHookable();

  /**
   * Sets the {@link IHookable} that TestNG calls in place of each test method. It replaces the one
   * that was set before.
   */
  void setHookable(@Nullable IHookable h);

  /**
   * Returns the {@link IConfigurable} that TestNG calls in place of each configuration method, or
   * {@code null} when none is set.
   */
  @Nullable
  IConfigurable getConfigurable();

  /**
   * Sets the {@link IConfigurable} that TestNG calls in place of each configuration method. It
   * replaces the one that was set before.
   */
  void setConfigurable(@Nullable IConfigurable c);

  /** Returns the execution listeners. */
  List<IExecutionListener> getExecutionListeners();

  /** Adds an execution listener. This default does nothing. */
  default void addExecutionListener(IExecutionListener l) {}

  /**
   * Adds an execution listener, unless one of the same class is there already. This default adds
   * nothing, and returns {@code false}.
   *
   * @return {@code true} when the listener was added.
   */
  default boolean addExecutionListenerIfAbsent(IExecutionListener l) {
    return false;
  }

  /** Returns the configuration listeners. */
  List<IConfigurationListener> getConfigurationListeners();

  /** Adds a configuration listener. */
  void addConfigurationListener(IConfigurationListener cl);

  /**
   * Tells if TestNG calls the {@code IInvokedMethodListener} listeners for a test that it skips.
   */
  boolean alwaysRunListeners();

  /**
   * Sets whether TestNG calls the {@code IInvokedMethodListener} listeners for a test that it
   * skips.
   */
  void setAlwaysRunListeners(boolean alwaysRun);

  /** Returns the factory that creates the dependency injector. */
  IInjectorFactory getInjectorFactory();

  /** Returns the factory that creates the thread pools of TestNG. */
  IExecutorServiceFactory getExecutorServiceFactory();

  /** Sets the factory that creates the thread pools of TestNG. */
  void setExecutorServiceFactory(IExecutorServiceFactory factory);

  /** Sets the factory that creates the dependency injector. */
  void setInjectorFactory(IInjectorFactory factory);

  /** Tells if the group rules also apply to a test method that an {@code <include>} tag names. */
  boolean getOverrideIncludedMethods();

  /**
   * Sets whether the group rules also apply to a test method that an {@code <include>} tag names.
   */
  void setOverrideIncludedMethods(boolean overrideIncludedMethods);

  /** Returns whether script-based method selection is enabled. */
  default boolean isScriptSelectionEnabled() {
    return RuntimeBehavior.isScriptSelectionEnabled();
  }

  /** Captures the script selection setting for an execution. */
  default void beginScriptSelection() {}

  /** Releases the script selection setting after an execution. */
  default void endScriptSelection() {}

  /** Sets whether script-based method selection is enabled. */
  default void setScriptSelectionEnabled(boolean enabled) {
    throw new UnsupportedOperationException();
  }

  /**
   * Sets whether TestNG reports each data provider row of a skipped test method as its own skip.
   * This default does nothing.
   */
  default void setReportAllDataDrivenTestsAsSkipped(boolean reportAllDataDrivenTestsAsSkipped) {}

  /**
   * Tells if TestNG reports each data provider row of a skipped test method as its own skip. This
   * default returns {@code false}.
   */
  default boolean getReportAllDataDrivenTestsAsSkipped() {
    return false;
  }

  /** Makes TestNG report a data provider failure as a test failure, not as a skip. */
  void propagateDataProviderFailureAsTestFailure();

  /** Tells if TestNG reports a data provider failure as a test failure. */
  boolean isPropagateDataProviderFailureAsTestFailure();

  /** Tells if the data providers of a suite share one thread pool. */
  boolean isShareThreadPoolForDataProviders();

  /** Sets whether the data providers of a suite share one thread pool. */
  void shareThreadPoolForDataProviders(boolean flag);

  /** Tells if the tests of a suite, with or without a data provider, share one thread pool. */
  boolean useGlobalThreadPool();

  /** Sets whether the tests of a suite, with or without a data provider, share one thread pool. */
  void shouldUseGlobalThreadPool(boolean flag);

  /**
   * Tells if TestNG creates the instances of a {@code @Factory} only when it needs them.
   *
   * <p>This setting covers the whole run. The {@code lazy-factory} attribute of a suite overrides
   * it, and {@code @Factory(lazy = ...)} overrides both. It applies only to a {@code @Factory} on a
   * constructor. This default returns {@code false}.
   *
   * @return {@code true} to create the instances late by default.
   */
  default boolean isLazyFactoryInstantiation() {
    return false;
  }

  /**
   * Sets whether TestNG creates the instances of a {@code @Factory} only when it needs them. This
   * default does nothing.
   */
  default void setLazyFactoryInstantiation(boolean lazyFactoryInstantiation) {}

  /**
   * Returns what TestNG does with a test method whose data provider returns no rows. This default
   * returns {@code SKIP}.
   */
  default EmptyDataProviderBehavior getEmptyDataProviderBehavior() {
    return EmptyDataProviderBehavior.SKIP;
  }

  /**
   * Sets what TestNG does with a test method whose data provider returns no rows. This default does
   * nothing.
   */
  default void setEmptyDataProviderBehavior(EmptyDataProviderBehavior behavior) {}
}
