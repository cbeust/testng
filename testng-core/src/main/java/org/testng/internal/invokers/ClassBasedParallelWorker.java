package org.testng.internal.invokers;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.testng.IMethodInstance;
import org.testng.ITestNGMethod;
import org.testng.internal.MethodInstance;
import org.testng.internal.Utils;
import org.testng.thread.IWorker;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;

/**
 * The worker factory for each case except {@code parallel="instances"} with {@code
 * group-by-instances}. It makes one worker for each test method in the list. For a class that must
 * run in one thread, it makes one worker for all the methods of that class in the list. A method of
 * that class that comes in a later list, for example after its dependencies, gets another worker.
 * That worker can run in another thread. The system property {@code testng.thread.affinity=true}
 * can keep it in the same thread. See {@code RuntimeBehavior.enforceThreadAffinity()}.
 */
class ClassBasedParallelWorker extends AbstractParallelWorker {

  private static Set<Class<?>> gatherClassesThatShouldRunSequentially(Arguments arguments) {
    Set<Class<?>> sequentialClasses = new HashSet<>();
    for (ITestNGMethod m : arguments.getMethods()) {
      Class<?> cls = m.getRealClass();
      org.testng.annotations.ITestAnnotation test =
          arguments.getFinder().findAnnotation(cls, org.testng.annotations.ITestAnnotation.class);

      // The class must run in one thread when its @Test has singleThreaded = true, or when the
      // parallel mode is "classes".
      if (isSequential(test, arguments.getTestContext().getCurrentXmlTest())) {
        sequentialClasses.add(cls);
      }
    }
    return sequentialClasses;
  }

  @Override
  public List<IWorker<ITestNGMethod>> createWorkers(Arguments arguments) {
    List<IWorker<ITestNGMethod>> result = new ArrayList<>();
    // The methods in this list of a class that must run in one thread all go to one worker. A
    // subclass of such a class is treated the same way.
    Set<Class<?>> sequentialClasses = gatherClassesThatShouldRunSequentially(arguments);

    List<IMethodInstance> methodInstances = new ArrayList<>();
    for (ITestNGMethod tm : arguments.getMethods()) {
      methodInstances.addAll(methodsToMultipleMethodInstances(tm));
    }

    Set<Class<?>> processedClasses = new HashSet<>();
    Map<String, String> params = null;
    Class<?> prevClass = null;
    for (IMethodInstance im : methodInstances) {
      Class<?> c = Utils.requireTestClassOf(im.getMethod()).getRealClass();
      if (!c.equals(prevClass)) {
        // Read the parameters again only when the class differs from the class of the method
        // before. The methods that follow, of the same class, use the same parameters.
        params = getParameters(im);
        prevClass = c;
      }
      // prevClass starts as null, so the first pass always sets params above.
      Map<String, String> currentParams = Objects.requireNonNull(params);
      if (shouldRunSequentially(c, sequentialClasses)) {
        if (!processedClasses.contains(c)) {
          processedClasses.add(c);
          // A class that must run in one thread: one worker for all its methods in the list.
          TestMethodWorker worker =
              createTestMethodWorker(arguments, methodInstances, currentParams, c);
          result.add(worker);
        }
      } else {
        // Any other class: one worker for each method.
        TestMethodWorker worker =
            createTestMethodWorker(arguments, Collections.singletonList(im), currentParams, c);
        result.add(worker);
      }
    }

    return result;
  }

  private static boolean shouldRunSequentially(Class<?> c, Set<Class<?>> sequentialClasses) {
    return sequentialClasses.contains(c)
        || sequentialClasses.stream().anyMatch(each -> each.isAssignableFrom(c));
  }

  private static List<IMethodInstance> findClasses(
      List<IMethodInstance> methodInstances, Class<?> c) {
    return methodInstances.stream()
        .filter(mi -> Utils.requireTestClassOf(mi.getMethod()).getRealClass() == c)
        .collect(Collectors.toList());
  }

  private static TestMethodWorker createTestMethodWorker(
      Arguments attributes,
      List<IMethodInstance> methodInstances,
      Map<String, String> params,
      Class<?> c) {
    IInvoker invoker = attributes.getInvoker();
    ITestInvoker testInvoker = invoker.getTestInvoker();
    IConfigInvoker configInvoker = invoker.getConfigInvoker();
    return new TestMethodWorker(
        testInvoker,
        configInvoker,
        findClasses(methodInstances, c),
        params,
        attributes.getConfigMethods(),
        attributes.getClassMethodMap(),
        attributes.getTestContext(),
        attributes.getListeners());
  }

  private List<MethodInstance> methodsToMultipleMethodInstances(ITestNGMethod... methods) {
    return Arrays.stream(methods).map(MethodInstance::new).collect(Collectors.toList());
  }

  private static boolean isSequential(
      org.testng.annotations.@Nullable ITestAnnotation test, XmlTest xmlTest) {
    return test != null && test.getSingleThreaded()
        || XmlSuite.ParallelMode.CLASSES.equals(xmlTest.getParallel());
  }

  private static Map<String, String> getParameters(IMethodInstance im) {
    ITestNGMethod method = im.getMethod();
    XmlTest xmlTest =
        Objects.requireNonNull(method.getXmlTest(), "a scheduled method belongs to a <test>");
    return method.findMethodParameters(xmlTest);
  }
}
