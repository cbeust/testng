package org.testng.internal;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.function.Supplier;
import org.testng.ISuite;
import org.testng.xml.XmlSuite;

/**
 * Holds the objects that TestNG shares in the run of one suite, one object for each type. For
 * example, it holds the thread pool that all the {@code <test>} tags of a suite share.
 *
 * <p>TestNG keeps one bag for each suite, so the shared objects need no singleton.
 */
public final class ObjectBag {

  private final Map<Class<?>, Object> bag = new ConcurrentHashMap<>();

  private static final Map<UUID, ObjectBag> instances = new ConcurrentHashMap<>();

  /**
   * Returns the bag of {@code suite}, and creates it when it does not exist.
   *
   * @param suite the suite.
   * @return the bag.
   */
  public static ObjectBag getInstance(ISuite suite) {
    return getInstance(suite.getXmlSuite());
  }

  /**
   * Returns the bag of {@code xmlSuite}, and creates it when it does not exist.
   *
   * @param xmlSuite the suite.
   * @return the bag.
   */
  public static ObjectBag getInstance(XmlSuite xmlSuite) {
    return instances.computeIfAbsent(xmlSuite.SUITE_ID, k -> new ObjectBag());
  }

  /**
   * Calls {@link #cleanup()} on the bag of {@code suite}, and then removes the bag.
   *
   * @param suite the suite.
   */
  public static void cleanup(ISuite suite) {
    UUID uid = suite.getXmlSuite().SUITE_ID;
    Optional.ofNullable(instances.get(uid)).ifPresent(ObjectBag::cleanup);
    instances.remove(uid);
  }

  /**
   * Returns the object of {@code type}. When the bag has none, {@code supplier} creates it.
   *
   * @param type the type of the object, which is also its key in the bag.
   * @param supplier the code that creates the object.
   * @return the object in the bag.
   */
  public Object createIfRequired(Class<?> type, Supplier<Object> supplier) {
    return bag.computeIfAbsent(type, t -> supplier.get());
  }

  /**
   * Calls {@link ExecutorService#shutdown()} on each thread pool in the bag, and empties the bag.
   */
  public void cleanup() {
    bag.values().stream()
        .filter(it -> it instanceof ExecutorService)
        .map(it -> (ExecutorService) it)
        .forEach(ExecutorService::shutdown);
    bag.clear();
  }
}
