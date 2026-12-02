package test.annotationtransformer.issue2730;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import org.testng.IAnnotationTransformer;
import org.testng.annotations.ITestAnnotation;

public class ClassLevelTransformer implements IAnnotationTransformer {

  private final List<Class<?>> transformedClasses = new ArrayList<>();

  @Override
  public void transform(
      ITestAnnotation annotation, Class testClass, Constructor testConstructor, Method testMethod) {
    if (testClass != null) {
      transformedClasses.add(testClass);
    }
  }

  public List<Class<?>> getTransformedClasses() {
    return transformedClasses;
  }
}
