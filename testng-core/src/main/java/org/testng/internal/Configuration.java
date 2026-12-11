package org.testng.internal;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ThreadPoolExecutor;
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
import org.testng.internal.annotations.DefaultAnnotationTransformer;
import org.testng.internal.annotations.IAnnotationFinder;
import org.testng.internal.annotations.JDK15AnnotationFinder;
import org.testng.internal.objects.GuiceBackedInjectorFactory;

/**
 * Holds the settings of a TestNG run, for example the listener factory and the thread pool factory.
 *
 * <p>{@link org.testng.TestNG} keeps one configuration, and the suite runners and test runners read
 * it.
 */
public class Configuration implements IConfiguration {

  private IAnnotationFinder m_annotationFinder;
  private @Nullable ITestObjectFactory m_objectFactory;
  private @Nullable IHookable m_hookable;
  private @Nullable IConfigurable m_configurable;

  private @Nullable ITestNGListenerFactory m_listenerFactory;

  private boolean shareThreadPoolForDataProviders = false;
  private final Map<Class<? extends IExecutionListener>, IExecutionListener> m_executionListeners =
      new LinkedHashMap<>();
  private final Map<Class<? extends IConfigurationListener>, IConfigurationListener>
      m_configurationListeners = new LinkedHashMap<>();
  private boolean alwaysRunListeners = true;
  private IExecutorServiceFactory executorServiceFactory = ThreadPoolExecutor::new;

  private IInjectorFactory injectorFactory = new GuiceBackedInjectorFactory();

  private @Nullable ListenerComparator listenerComparator;
  private boolean overrideIncludedMethods = false;
  private @Nullable Boolean scriptSelectionEnabled;
  private @Nullable Boolean executionScriptSelectionEnabled;

  private boolean includeAllDataDrivenTestsWhenSkipping;

  private boolean propagateDataProviderFailureAsTestFailure;

  private boolean useGlobalThreadPool = false;

  private boolean lazyFactoryInstantiation = false;

  private EmptyDataProviderBehavior emptyDataProviderBehavior = EmptyDataProviderBehavior.SKIP;

  /**
   * Creates a configuration that reads annotations with a {@link JDK15AnnotationFinder} and the
   * default annotation transformer.
   */
  public Configuration() {
    this(new JDK15AnnotationFinder(new DefaultAnnotationTransformer()));
  }

  /**
   * Creates a configuration that reads annotations with {@code finder}.
   *
   * @param finder the finder that reads the annotations.
   */
  public Configuration(IAnnotationFinder finder) {
    m_annotationFinder = finder;
  }

  @Override
  public IAnnotationFinder getAnnotationFinder() {
    return m_annotationFinder;
  }

  @Override
  public void setAnnotationFinder(IAnnotationFinder finder) {
    m_annotationFinder = finder;
  }

  @Override
  public void setListenerFactory(@Nullable ITestNGListenerFactory testNGListenerFactory) {
    this.m_listenerFactory = testNGListenerFactory;
  }

  @Override
  public @Nullable ITestNGListenerFactory getListenerFactory() {
    return m_listenerFactory;
  }

  @Override
  public void setListenerComparator(@Nullable ListenerComparator comparator) {
    this.listenerComparator = comparator;
  }

  @Override
  public @Nullable ListenerComparator getListenerComparator() {
    return listenerComparator;
  }

  @Override
  public @Nullable ITestObjectFactory getObjectFactory() {
    return m_objectFactory;
  }

  @Override
  public void setObjectFactory(@Nullable ITestObjectFactory factory) {
    m_objectFactory = factory;
  }

  @Override
  public @Nullable IHookable getHookable() {
    return m_hookable;
  }

  @Override
  public void setHookable(@Nullable IHookable h) {
    m_hookable = h;
  }

  @Override
  public @Nullable IConfigurable getConfigurable() {
    return m_configurable;
  }

  @Override
  public void setConfigurable(@Nullable IConfigurable c) {
    m_configurable = c;
  }

  @Override
  public List<IExecutionListener> getExecutionListeners() {
    return new ArrayList<>(m_executionListeners.values());
  }

  @Override
  public boolean addExecutionListenerIfAbsent(IExecutionListener l) {
    return m_executionListeners.putIfAbsent(l.getClass(), l) == null;
  }

  @Override
  public List<IConfigurationListener> getConfigurationListeners() {
    return new ArrayList<>(m_configurationListeners.values());
  }

  @Override
  public void addConfigurationListener(IConfigurationListener cl) {
    m_configurationListeners.put(cl.getClass(), cl);
  }

  @Override
  public void setAlwaysRunListeners(boolean alwaysRunListeners) {
    this.alwaysRunListeners = alwaysRunListeners;
  }

  @Override
  public void setExecutorServiceFactory(IExecutorServiceFactory executorServiceFactory) {
    this.executorServiceFactory = Objects.requireNonNull(executorServiceFactory);
  }

  @Override
  public IExecutorServiceFactory getExecutorServiceFactory() {
    return executorServiceFactory;
  }

  @Override
  public boolean alwaysRunListeners() {
    return alwaysRunListeners;
  }

  @Override
  public void setInjectorFactory(IInjectorFactory factory) {
    this.injectorFactory = factory;
  }

  @Override
  public IInjectorFactory getInjectorFactory() {
    return this.injectorFactory;
  }

  @Override
  public boolean getOverrideIncludedMethods() {
    return this.overrideIncludedMethods;
  }

  @Override
  public void setOverrideIncludedMethods(boolean overrideIncludedMethods) {
    this.overrideIncludedMethods = overrideIncludedMethods;
  }

  @Override
  public boolean isScriptSelectionEnabled() {
    if (executionScriptSelectionEnabled != null) {
      return executionScriptSelectionEnabled;
    }
    return scriptSelectionEnabled != null
        ? scriptSelectionEnabled
        : IConfiguration.super.isScriptSelectionEnabled();
  }

  public boolean beginScriptSelection() {
    if (executionScriptSelectionEnabled != null) {
      return false;
    }
    executionScriptSelectionEnabled =
        scriptSelectionEnabled != null
            ? scriptSelectionEnabled
            : RuntimeBehavior.isScriptSelectionEnabled();
    return true;
  }

  public void endScriptSelection() {
    executionScriptSelectionEnabled = null;
  }

  @Override
  public void setScriptSelectionEnabled(boolean enabled) {
    scriptSelectionEnabled = enabled;
  }

  @Override
  public void setReportAllDataDrivenTestsAsSkipped(boolean reportAllDataDrivenTestsAsSkipped) {
    this.includeAllDataDrivenTestsWhenSkipping = reportAllDataDrivenTestsAsSkipped;
  }

  @Override
  public boolean getReportAllDataDrivenTestsAsSkipped() {
    return this.includeAllDataDrivenTestsWhenSkipping;
  }

  @Override
  public void propagateDataProviderFailureAsTestFailure() {
    this.propagateDataProviderFailureAsTestFailure = true;
  }

  @Override
  public boolean isPropagateDataProviderFailureAsTestFailure() {
    return propagateDataProviderFailureAsTestFailure;
  }

  @Override
  public boolean isShareThreadPoolForDataProviders() {
    return this.shareThreadPoolForDataProviders;
  }

  @Override
  public void shareThreadPoolForDataProviders(boolean flag) {
    this.shareThreadPoolForDataProviders = flag;
  }

  @Override
  public boolean useGlobalThreadPool() {
    return this.useGlobalThreadPool;
  }

  @Override
  public void shouldUseGlobalThreadPool(boolean flag) {
    this.useGlobalThreadPool = flag;
  }

  @Override
  public boolean isLazyFactoryInstantiation() {
    return this.lazyFactoryInstantiation;
  }

  @Override
  public void setLazyFactoryInstantiation(boolean lazyFactoryInstantiation) {
    this.lazyFactoryInstantiation = lazyFactoryInstantiation;
  }

  @Override
  public EmptyDataProviderBehavior getEmptyDataProviderBehavior() {
    return this.emptyDataProviderBehavior;
  }

  @Override
  public void setEmptyDataProviderBehavior(EmptyDataProviderBehavior emptyDataProviderBehavior) {
    this.emptyDataProviderBehavior = Objects.requireNonNull(emptyDataProviderBehavior);
  }
}
