package org.testng.internal;

import static java.util.Objects.requireNonNull;
import static org.assertj.core.api.Assertions.assertThat;

import org.testng.ITestNGMethod;
import org.testng.ITestObjectFactory;
import org.testng.Reporter;
import org.testng.TestNGException;
import org.testng.annotations.Test;
import org.testng.internal.annotations.IAnnotationFinder;
import org.testng.internal.annotations.JDK15AnnotationFinder;
import org.testng.internal.issue2195.TestClass;
import test.tmp.AnnotationTransformer;

public class MethodHelperTest {

  @Test(expectedExceptions = {TestNGException.class})
  public void findDependedUponMethods() throws NoSuchMethodException {

    TestClass testClass = new TestClass();
    ConstructorOrMethod constructorOrMethod =
        new ConstructorOrMethod(testClass.getClass().getMethod("dummyMethod"));
    IAnnotationFinder annotationFinder = new JDK15AnnotationFinder(new AnnotationTransformer());
    ITestNGMethod method =
        new ConfigurationMethod(
            new ITestObjectFactory() {},
            constructorOrMethod,
            annotationFinder,
            false,
            false,
            false,
            false,
            false,
            false,
            true,
            false,
            false,
            new String[0],
            new String[0],
            Utils.requireTestContextOf(requireNonNull(Reporter.getCurrentTestResult()))
                .getCurrentXmlTest(),
            new IObject.IdentifiableObject(testClass));
    method.addMethodDependedUpon("dummyDependsOnMethod");
    ITestNGMethod[] methods = new ITestNGMethod[0];

    MethodHelper.findDependedUponMethods(method, methods);
  }

  @Test
  public void qualifiedMethodNameIsJavaIdentifiersJoinedByDots() {
    assertThat(MethodHelper.isQualifiedMethodName("com.example.Base.prepare")).isTrue();
    // U+10400, a letter outside the Basic Multilingual Plane, takes two chars.
    assertThat(MethodHelper.isQualifiedMethodName("com.example.Base.\uD801\uDC00")).isTrue();
    assertThat(MethodHelper.isQualifiedMethodName("init.*")).isFalse();
    assertThat(MethodHelper.isQualifiedMethodName("init01|init.[12]")).isFalse();
    assertThat(MethodHelper.isQualifiedMethodName("com.example..prepare")).isFalse();
  }
}
