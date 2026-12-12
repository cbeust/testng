package org.testng.internal.annotations;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Arrays;
import org.jspecify.annotations.Nullable;
import org.testng.annotations.ITestAnnotation;
import org.testng.annotations.Ignore;
import org.testng.internal.Utils;
import org.testng.internal.reflect.ReflectionHelper;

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
 *       does not count. The search reads the {@code package-info} of every parent package, even
 *       when Java has loaded no class in it (GITHUB-3726).
 * </ul>
 *
 * <p>Each search through a class and its superclasses stops at the nearest {@code @Ignore}. Each
 * search through a package and its parent packages stops at the first one. For each {@code @Ignore}
 * that a search finds and that has a value, the transformer adds the value to the front of the
 * description. Two searches can find the same {@code @Ignore}, and then its value appears twice
 * (GITHUB-3729). The transformer does not change a {@code @Test} that is already disabled.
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
      ignoreTest(annotation, testMethod.getAnnotation(Ignore.class));
      typedTestClass = testMethod.getDeclaringClass();
    }
    ignoreTestAtClass(typedTestClass, annotation);
    ignoreTestAtClass(clazz, annotation);
  }

  private static void ignoreTestAtClass(@Nullable Class<?> clazz, ITestAnnotation annotation) {
    if (clazz != null) {
      ignoreTest(annotation, ReflectionHelper.findAnnotation(clazz, Ignore.class));
      Package testPackage = clazz.getPackage();
      if (testPackage != null) {
        ignoreTest(annotation, findAnnotation(testPackage, clazz.getClassLoader()));
      }
    }
  }

  private static void ignoreTest(ITestAnnotation annotation, @Nullable Ignore ignore) {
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
  private static @Nullable Ignore findAnnotation(
      @Nullable Package testPackage, @Nullable ClassLoader loader) {
    if (testPackage == null) {
      return null;
    }
    return findAnnotation(testPackage.getName(), loader);
  }

  /**
   * Looks for {@code @Ignore} in the named package and, when the package holds none, repeats the
   * search in its parent packages. A package in which Java has loaded no class has no {@code
   * Package} object, so its {@code package-info} is loaded on demand to read the annotation from it
   * (GITHUB-3726).
   */
  @SuppressWarnings("deprecation")
  private static @Nullable Ignore findAnnotation(String packageName, @Nullable ClassLoader loader) {
    Package testPackage = Package.getPackage(packageName);
    if (testPackage == null && loader != null) {
      try {
        Class<?> packageInfo = Class.forName(packageName + ".package-info", false, loader);
        testPackage = packageInfo.getPackage();
      } catch (ClassNotFoundException | LinkageError e) {
        // The package has no package-info, so it carries no annotations.
      }
    }
    if (testPackage != null) {
      Ignore result = testPackage.getAnnotation(Ignore.class);
      if (result != null) {
        return result;
      }
    }
    String[] parts = Utils.splitOnLiteral(packageName, ".");
    String[] parentParts = Arrays.copyOf(parts, parts.length - 1);
    String parentPackageName = String.join(".", parentParts);
    if (parentPackageName.isEmpty()) {
      return null;
    }
    return findAnnotation(parentPackageName, loader);
  }
}
