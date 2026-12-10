package org.testng.internal;

import java.util.Collection;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import org.jspecify.annotations.Nullable;
import org.testng.IParameterResolver;
import org.testng.ListenerComparator;
import org.testng.log4testng.Logger;

/**
 * Holds the {@link IParameterResolver}s of one suite.
 *
 * <p>It is not part of {@link org.testng.DataProviderHolder}, because a resolver owns a parameter
 * also when the method has no data provider. Each {@link org.testng.SuiteRunner} creates one holder
 * and gives the same object to each of its {@code TestRunner}s. So a resolver that TestNG adds
 * while it prepares the suite applies to each {@code <test>} of the suite.
 */
public class ParameterResolverHolder {

  private static final Logger LOGGER = Logger.getLogger(ParameterResolverHolder.class);

  private final Map<Class<?>, IParameterResolver> resolvers = new ConcurrentHashMap<>();
  private final @Nullable ListenerComparator listenerComparator;

  /**
   * Creates an empty holder.
   *
   * @param configuration the configuration of the run. Its listener comparator sets the order of
   *     the resolvers.
   */
  public ParameterResolverHolder(IConfiguration configuration) {
    this.listenerComparator = Objects.requireNonNull(configuration).getListenerComparator();
  }

  /**
   * Returns the resolvers, in the order of the listener comparator. Without a comparator, the order
   * is not fixed.
   *
   * @return the resolvers. The caller cannot change the collection.
   */
  public Collection<IParameterResolver> getResolvers() {
    return ListenerComparator.sort(resolvers.values(), listenerComparator);
  }

  /**
   * Adds {@code resolver}, unless the holder has a resolver of the same class. The holder keeps one
   * resolver for each class, the first one that it gets.
   *
   * <p>The suite and a runner can both add the same instance, and that is not an error. A different
   * instance of the same class can have a different configuration, so the holder logs a warning
   * when it leaves one out. {@code TestNG.addListener} logs a duplicate listener the same way.
   *
   * @param resolver the resolver to add.
   */
  @SuppressWarnings("ReferenceEquality") // The same instance twice must not log a warning.
  public void addResolver(IParameterResolver resolver) {
    IParameterResolver kept = resolvers.putIfAbsent(resolver.getClass(), resolver);
    if (kept != null && kept != resolver) {
      LOGGER.warn(
          "Ignoring a second instance of parameter resolver "
              + resolver.getClass().getName()
              + ": resolvers are registered once per class, and the first instance is kept");
    }
  }

  /**
   * Adds each resolver of {@code toAdd}, as {@link #addResolver(IParameterResolver)} does.
   *
   * @param toAdd the resolvers to add.
   */
  public void addResolvers(Collection<IParameterResolver> toAdd) {
    toAdd.forEach(this::addResolver);
  }
}
