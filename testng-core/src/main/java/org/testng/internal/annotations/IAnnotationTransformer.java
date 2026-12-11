package org.testng.internal.annotations;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import org.jspecify.annotations.Nullable;
import org.testng.annotations.ITestAnnotation;

/**
 * An annotation transformer that can also learn the class in which TestNG found a {@code @Test}.
 * For a transformer of this type, the annotation finder calls {@link #transform(ITestAnnotation,
 * Class, Constructor, Method, Class)} in place of the method with four parameters.
 */
public interface IAnnotationTransformer extends org.testng.IAnnotationTransformer {

  /**
   * Changes a {@code @Test} annotation. The default does nothing.
   *
   * <p>Only one of {@code testClass}, {@code testConstructor} and {@code testMethod} is not {@code
   * null}.
   *
   * @param annotation the annotation to change.
   * @param testClass the class, when TestNG reads the annotation for a class. Otherwise {@code
   *     null}.
   * @param testConstructor the constructor, when TestNG reads the annotation for a constructor.
   *     Otherwise {@code null}.
   * @param testMethod the method, when TestNG reads the annotation for a method. Otherwise {@code
   *     null}. A method with no {@code @Test} of its own gets the {@code @Test} of its class. Then
   *     the annotation comes from the class, but this parameter still holds the method.
   * @param occurringClazz the class in which TestNG found the annotation, or {@code null}. For an
   *     inherited method, this can be a subclass of the class that declares it.
   */
  default void transform(
      ITestAnnotation annotation,
      @Nullable Class testClass,
      @Nullable Constructor testConstructor,
      @Nullable Method testMethod,
      @Nullable Class<?> occurringClazz) {
    // Does nothing by default.
  }
}
