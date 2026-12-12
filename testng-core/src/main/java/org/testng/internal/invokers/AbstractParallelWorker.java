package org.testng.internal.invokers;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.testng.ClassMethodMap;
import org.testng.IClassListener;
import org.testng.ITestContext;
import org.testng.ITestNGMethod;
import org.testng.internal.ConfigurationGroupMethods;
import org.testng.internal.annotations.IAnnotationFinder;
import org.testng.thread.IWorker;
import org.testng.xml.XmlSuite;

/**
 * Creates the workers that run the test methods of a {@code <test>}. Each worker runs one or more
 * test methods, with their configuration methods. {@code TestRunner} uses it for a sequential run
 * and for a parallel run.
 */
public abstract class AbstractParallelWorker {

  /**
   * Returns the worker factory for a {@code <test>}. With {@code parallel="instances"} and {@code
   * group-by-instances}, one worker runs the methods of each test instance that are in one list. In
   * each other case, the workers are made for each method, or for each class that must run in one
   * thread.
   *
   * @param mode the {@code parallel} mode of the {@code <test>}.
   * @param groupByInstances the {@code group-by-instances} value of the {@code <test>}.
   * @return the worker factory.
   */
  public static AbstractParallelWorker newWorker(
      XmlSuite.ParallelMode mode, boolean groupByInstances) {
    if (XmlSuite.ParallelMode.INSTANCES.equals(mode) && groupByInstances) {
      return new InstanceBasedParallelParallelWorker();
    }
    return new ClassBasedParallelWorker();
  }

  /**
   * Creates the workers for the test methods in {@code arguments}.
   *
   * @param arguments the test methods, and the objects that the workers need to run them.
   * @return the workers. Each test method of {@code arguments} goes to one worker.
   */
  public abstract List<IWorker<ITestNGMethod>> createWorkers(Arguments arguments);

  /** The test methods to make workers for, and the objects that the workers need to run them. */
  public static class Arguments {
    private final List<ITestNGMethod> methods;
    private final IInvoker invoker;
    private final ConfigurationGroupMethods configMethods;
    private final ClassMethodMap classMethodMap;
    private final List<IClassListener> listeners;
    private final ITestContext testContext;
    private final IAnnotationFinder finder;

    private Arguments(
        List<ITestNGMethod> methods,
        IInvoker invoker,
        ConfigurationGroupMethods configMethods,
        ClassMethodMap classMethodMap,
        List<IClassListener> listeners,
        ITestContext testContext,
        IAnnotationFinder finder) {
      this.methods = methods;
      this.invoker = invoker;
      this.configMethods = configMethods;
      this.classMethodMap = classMethodMap;
      this.listeners = listeners;
      this.testContext = testContext;
      this.finder = finder;
    }

    /**
     * Returns the test methods to make workers for.
     *
     * @return the test methods, as a list that cannot be changed.
     */
    public List<ITestNGMethod> getMethods() {
      return Collections.unmodifiableList(methods);
    }

    /**
     * Returns the invoker that runs the test methods and the configuration methods.
     *
     * @return the invoker.
     */
    public IInvoker getInvoker() {
      return invoker;
    }

    /**
     * Returns the {@code @BeforeGroups} and {@code @AfterGroups} methods of the {@code <test>}.
     *
     * @return the group configuration methods.
     */
    public ConfigurationGroupMethods getConfigMethods() {
      return configMethods;
    }

    /**
     * Returns the test methods of each test instance. The workers use it to decide when to run the
     * {@code @BeforeClass} and {@code @AfterClass} methods.
     *
     * @return the test methods of each test instance.
     */
    public ClassMethodMap getClassMethodMap() {
      return classMethodMap;
    }

    List<IClassListener> getListeners() {
      return Collections.unmodifiableList(listeners);
    }

    /**
     * Returns the context of the {@code <test>}.
     *
     * @return the test context.
     */
    public ITestContext getTestContext() {
      return testContext;
    }

    /**
     * Returns the annotation finder of the run.
     *
     * @return the annotation finder.
     */
    public IAnnotationFinder getFinder() {
      return finder;
    }

    /** Builds an {@link Arguments} object. Each value must be set before {@link #build()}. */
    public static class Builder {
      private @Nullable List<ITestNGMethod> methods;
      private @Nullable IInvoker invoker;
      private @Nullable ConfigurationGroupMethods configMethods;
      private @Nullable ClassMethodMap classMethodMap;
      private @Nullable List<IClassListener> listeners;
      private @Nullable ITestContext testContext;
      private @Nullable IAnnotationFinder finder;

      /**
       * Sets the test methods to make workers for.
       *
       * @return this builder.
       */
      public Builder methods(List<ITestNGMethod> methods) {
        this.methods = methods;
        return this;
      }

      /**
       * Sets the invoker that runs the methods.
       *
       * @return this builder.
       */
      public Builder invoker(IInvoker invoker) {
        this.invoker = invoker;
        return this;
      }

      /**
       * Sets the group configuration methods of the {@code <test>}.
       *
       * @return this builder.
       */
      public Builder configMethods(ConfigurationGroupMethods configMethods) {
        this.configMethods = configMethods;
        return this;
      }

      /**
       * Sets the test methods of each test instance.
       *
       * @return this builder.
       */
      public Builder classMethodMap(ClassMethodMap classMethodMap) {
        this.classMethodMap = classMethodMap;
        return this;
      }

      /**
       * Sets the class listeners. The builder keeps a copy of {@code listeners}.
       *
       * @return this builder.
       */
      public Builder listeners(Collection<IClassListener> listeners) {
        this.listeners = new ArrayList<>(listeners);
        return this;
      }

      /**
       * Sets the context of the {@code <test>}.
       *
       * @return this builder.
       */
      public Builder testContext(ITestContext testContext) {
        this.testContext = testContext;
        return this;
      }

      /**
       * Sets the annotation finder.
       *
       * @return this builder.
       */
      public Builder finder(IAnnotationFinder finder) {
        this.finder = finder;
        return this;
      }

      /**
       * Creates the {@link Arguments} object.
       *
       * @return the new object.
       * @throws NullPointerException when a value is not set.
       */
      public Arguments build() {
        return new Arguments(
            Objects.requireNonNull(methods),
            Objects.requireNonNull(invoker),
            Objects.requireNonNull(configMethods),
            Objects.requireNonNull(classMethodMap),
            Objects.requireNonNull(listeners),
            Objects.requireNonNull(testContext),
            Objects.requireNonNull(finder));
      }
    }
  }
}
