package org.testng.internal.invokers;

import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.testng.ITestNGMethod;

/**
 * The values that the invokers need to run a test method or a configuration method. The subclasses
 * add the values that each kind of call needs.
 */
public class Arguments {

  /** The test class instance of the call, or {@code null}. See {@link #getInstance()}. */
  protected final @Nullable Object instance;

  /** The test method of the call, or {@code null}. See {@link #getTestMethod()}. */
  protected final @Nullable ITestNGMethod tm;

  /** The {@code testng.xml} parameters of the call, by name. See {@link #getParameters()}. */
  protected final Map<String, String> params;

  /**
   * Creates the arguments of one call.
   *
   * @param instance the test class instance, or {@code null} when the call has none.
   * @param tm the test method, or {@code null} when the call has none.
   * @param params the {@code testng.xml} parameters of the call, by name.
   */
  protected Arguments(
      @Nullable Object instance, @Nullable ITestNGMethod tm, Map<String, String> params) {
    this.instance = instance;
    this.tm = tm;
    this.params = params;
  }

  /**
   * Returns the test class instance of the call. It is {@code null} when the call has none. For
   * example, a call that runs the {@code @BeforeSuite} methods has no instance.
   *
   * @return the instance, or {@code null}.
   */
  public @Nullable Object getInstance() {
    return instance;
  }

  /**
   * Returns the test method of the call. For a configuration method, it is the test method that the
   * configuration method runs for. It is {@code null} when there is no such test method, as for a
   * {@code @BeforeClass} method.
   *
   * @return the test method, or {@code null}.
   */
  public @Nullable ITestNGMethod getTestMethod() {
    return tm;
  }

  /**
   * Returns the {@code testng.xml} parameters of the call, by name. The tags that they come from
   * depend on the caller. For example, a call that runs {@code @BeforeSuite} methods gets the
   * parameters of the {@code <suite>}. A test method also gets the parameters of its {@code
   * <test>}, its {@code <class>} and its {@code <include>}. A tag can replace a value with the same
   * name from a tag around it.
   *
   * @return the parameters. The map can be empty.
   */
  public Map<String, String> getParameters() {
    return params;
  }
}
