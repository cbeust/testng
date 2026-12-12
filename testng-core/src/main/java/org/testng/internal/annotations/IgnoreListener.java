package org.testng.internal.annotations;

import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.testng.annotations.ITestAnnotation;
import org.testng.annotations.Ignore;
import org.testng.internal.Utils;

/**
 * An annotation transformer that applies {@code @Ignore}. It disables a {@code @Test} when one of
 * these has {@code @Ignore}:
 *
 * <ul>
 *   <li>The method.
 *   <li>The class that declares the method. When the annotation is on a class, that class.
 *   <li>The class in which TestNG found the annotation.
 *   <li>A superclass of one of these two classes.
 *   <li>The package of one of these two classes, or a parent package. The package of a superclass
 *       does not count. The search for a parent package stops at a package in which Java has loaded
 *       no class (GITHUB-3726).
 * </ul>
 *
 * <p>Each search through a class and its superclasses stops at the nearest {@code @Ignore}. Each
 * search through a package and its parent packages stops at the first one. For each {@code @Ignore}
 * that a search finds and that has a value, the transformer adds the value to the front of the
 * description. If both searches find the same declaration, the transformer adds its value once. The
 * transformer does not change a {@code @Test} that is already disabled.
 */
public class IgnoreListener implements IAnnotationTransformer {

  @Override
  public void transform(
      ITestAnnotation annotation,
      @Nullable Class testClass,
      @Nullable Constructor testConstructor,
      @Nullable Method testMethod) {
    transform(annotation, testClass, testConstructor, testMethod, null);
  }

  @Override
  public void transform(
      ITestAnnotation annotation,
      @Nullable Class testClass,
      @Nullable Constructor tc,
      @Nullable Method testMethod,
      @Nullable Class<?> clazz) {
    if (!annotation.getEnabled()) {
      return;
    }
    Class<?> typedTestClass = testClass;
    if (testMethod != null) {
      ignoreTest(annotation, testMethod);
      typedTestClass = testMethod.getDeclaringClass();
    }
    Class<?> ignoredClass = findIgnoredClass(typedTestClass);
    Package ignoredPackage =
        findIgnoredPackage(typedTestClass == null ? null : typedTestClass.getPackage());
    ignoreTest(annotation, ignoredClass);
    ignoreTest(annotation, ignoredPackage);
    if (clazz != null && clazz != typedTestClass) {
      Class<?> otherClass = findIgnoredClass(clazz);
      if (otherClass != ignoredClass) {
        ignoreTest(annotation, otherClass);
      }
      Package otherPackage = findIgnoredPackage(clazz.getPackage());
      if (!Objects.equals(otherPackage, ignoredPackage)) {
        ignoreTest(annotation, otherPackage);
      }
    }
  }

  private static @Nullable Class<?> findIgnoredClass(@Nullable Class<?> clazz) {
    while (clazz != null && !clazz.isAnnotationPresent(Ignore.class)) {
      clazz = clazz.getSuperclass();
    }
    return clazz;
  }

  private static void ignoreTest(ITestAnnotation annotation, @Nullable AnnotatedElement source) {
    Ignore ignore = source == null ? null : source.getAnnotation(Ignore.class);
    if (ignore == null) {
      return;
    }
    annotation.setEnabled(false);
    updateDescription(annotation, ignore);
  }

  private static void updateDescription(ITestAnnotation annotation, Ignore ignore) {
    if (ignore.value().isEmpty()) {
      return;
    }
    String ignoredDescription;
    if (annotation.getDescription() == null || annotation.getDescription().isEmpty()) {
      ignoredDescription = ignore.value();
    } else {
      ignoredDescription = ignore.value() + ": " + annotation.getDescription();
    }
    annotation.setDescription(ignoredDescription);
  }

  @SuppressWarnings("deprecation")
  private static @Nullable Package findIgnoredPackage(@Nullable Package testPackage) {
    if (testPackage == null || testPackage.isAnnotationPresent(Ignore.class)) {
      return testPackage;
    }
    String[] parts = Utils.splitOnLiteral(testPackage.getName(), ".");
    String[] parentParts = Arrays.copyOf(parts, parts.length - 1);
    String parentPackageName = String.join(".", parentParts);
    if (parentPackageName.isEmpty()) {
      return null;
    }
    return findIgnoredPackage(Package.getPackage(parentPackageName));
  }
}
