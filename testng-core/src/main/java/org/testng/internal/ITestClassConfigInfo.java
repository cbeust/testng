package org.testng.internal;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.testng.ITestClass;
import org.testng.ITestNGMethod;

/** Gives the configuration methods of a test class, for each test instance of the class. */
public interface ITestClassConfigInfo {

  /**
   * Returns the {@code @BeforeClass} methods of all the test instances.
   *
   * @return the methods.
   */
  List<ITestNGMethod> getAllBeforeClassMethods();

  /**
   * Returns the {@code @AfterClass} methods of all the test instances.
   *
   * @return the methods.
   */
  List<ITestNGMethod> getAllAfterClassMethods();

  /**
   * Returns the {@code @BeforeClass} methods of one test instance.
   *
   * @param instanceId the id of the instance.
   * @return the methods, or an empty list when the instance has none.
   */
  List<ITestNGMethod> getInstanceBeforeClassMethods(@Nullable UUID instanceId);

  /**
   * Returns the {@code @AfterClass} methods of one test instance.
   *
   * @param instanceId the id of the instance.
   * @return the methods, or an empty list when the instance has none.
   */
  List<ITestNGMethod> getInstanceAfterClassMethods(@Nullable UUID instanceId);

  /**
   * Returns the {@code @BeforeMethod} methods of one test instance.
   *
   * <p>This default returns an empty list, which does not mean that the instance has none. A caller
   * must use {@link ITestClass#getBeforeTestMethods()}, unless the implementation overrides this
   * method.
   *
   * @param instanceId the id of the instance.
   * @return the methods, or an empty list.
   */
  default List<ITestNGMethod> getInstanceBeforeTestMethods(@Nullable UUID instanceId) {
    return Collections.emptyList();
  }

  /**
   * Returns the {@code @AfterMethod} methods of one test instance.
   *
   * <p>This default returns an empty list, which does not mean that the instance has none. A caller
   * must use {@link ITestClass#getAfterTestMethods()}, unless the implementation overrides this
   * method.
   *
   * @param instanceId the id of the instance.
   * @return the methods, or an empty list.
   */
  default List<ITestNGMethod> getInstanceAfterTestMethods(@Nullable UUID instanceId) {
    return Collections.emptyList();
  }

  /**
   * Returns the {@code @BeforeClass} methods of all the test instances of {@code tc}.
   *
   * @param tc the test class.
   * @return the methods, or a new empty list when {@code tc} is not an {@link
   *     ITestClassConfigInfo}.
   */
  static List<ITestNGMethod> allBeforeClassMethods(ITestClass tc) {
    if (tc instanceof ITestClassConfigInfo) {
      return ((ITestClassConfigInfo) tc).getAllBeforeClassMethods();
    }
    return new ArrayList<>();
  }

  /**
   * Returns the {@code @AfterClass} methods of all the test instances of {@code tc}.
   *
   * @param tc the test class.
   * @return the methods, or a new empty list when {@code tc} is not an {@link
   *     ITestClassConfigInfo}.
   */
  static List<ITestNGMethod> allAfterClassMethods(ITestClass tc) {
    if (tc instanceof ITestClassConfigInfo) {
      return ((ITestClassConfigInfo) tc).getAllAfterClassMethods();
    }
    return new ArrayList<>();
  }
}
