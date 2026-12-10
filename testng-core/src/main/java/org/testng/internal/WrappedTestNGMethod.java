package org.testng.internal;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.jspecify.annotations.Nullable;
import org.testng.IClass;
import org.testng.IFactoryInstance;
import org.testng.IRetryAnalyzer;
import org.testng.ITestClass;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.xml.XmlTest;

/**
 * Wraps a test method so that the method graph can hold the method a second time. Each call goes to
 * the wrapped method, except {@link #hashCode()}, {@link #equals(Object)} and {@link
 * #getInstanceId()}.
 *
 * <p>The hash code is the hash code of the wrapped method times a random number. So it almost
 * always differs from the hash code of the wrapped method. The wrapper equals the wrapped method,
 * but a wrapped {@link BaseTestMethod} does not equal the wrapper. This breaks the contracts of
 * {@link Object#equals(Object)} and {@link Object#hashCode()}. Only the method graph relies on it.
 */
public class WrappedTestNGMethod implements ITestNGMethod, IInstanceIdentity {
  private final ITestNGMethod testNGMethod;
  private final int multiplicationFactor = new Random().nextInt();

  private final @Nullable UUID uuid;

  /**
   * Wraps a test method. When the method is a {@link BaseTestMethod}, the wrapper takes the id of
   * the test instance of the method. That id is {@code null} when the method has no instance. For
   * any other method, the wrapper makes a random id.
   *
   * @param testNGMethod the method to wrap.
   */
  public WrappedTestNGMethod(ITestNGMethod testNGMethod) {
    this.testNGMethod = testNGMethod;
    uuid =
        testNGMethod instanceof BaseTestMethod
            ? ((BaseTestMethod) testNGMethod).getInstanceId()
            : UUID.randomUUID();
  }

  /**
   * Tells whether {@link #getInstanceId()} is the instance id of the wrapped method. A wrapper
   * around a method that is not a {@link BaseTestMethod} makes a random id. The index of
   * configuration methods has no entry for that id.
   *
   * @return {@code true} when the wrapped method is a {@link BaseTestMethod}.
   */
  public boolean hasDelegatedInstanceId() {
    return testNGMethod instanceof BaseTestMethod;
  }

  @Override
  public Class<?> getRealClass() {
    return testNGMethod.getRealClass();
  }

  @Override
  public Set<ITestNGMethod> upstreamDependencies() {
    return testNGMethod.upstreamDependencies();
  }

  @Override
  public Set<ITestNGMethod> downstreamDependencies() {
    return testNGMethod.downstreamDependencies();
  }

  @Override
  public @Nullable ITestClass getTestClass() {
    return testNGMethod.getTestClass();
  }

  @Override
  public void setTestClass(ITestClass cls) {
    testNGMethod.setTestClass(cls);
  }

  @Override
  public String getMethodName() {
    return testNGMethod.getMethodName();
  }

  @Override
  public @Nullable Object getInstance() {
    return testNGMethod.getInstance();
  }

  @Override
  public Optional<IFactoryInstance> getFactoryInstance() {
    return testNGMethod.getFactoryInstance();
  }

  @Override
  public long[] getInstanceHashCodes() {
    return testNGMethod.getInstanceHashCodes();
  }

  @Override
  public String[] getGroups() {
    return testNGMethod.getGroups();
  }

  @Override
  public String[] getGroupsDependedUpon() {
    return testNGMethod.getGroupsDependedUpon();
  }

  @Override
  public @Nullable String getMissingGroup() {
    return testNGMethod.getMissingGroup();
  }

  @Override
  public void setMissingGroup(@Nullable String group) {
    testNGMethod.setMissingGroup(group);
  }

  @Override
  public String[] getBeforeGroups() {
    return testNGMethod.getBeforeGroups();
  }

  @Override
  public String[] getAfterGroups() {
    return testNGMethod.getAfterGroups();
  }

  @Override
  public String[] getMethodsDependedUpon() {
    return testNGMethod.getMethodsDependedUpon();
  }

  @Override
  public void addMethodDependedUpon(String methodName) {
    testNGMethod.addMethodDependedUpon(methodName);
  }

  @Override
  public boolean isTest() {
    return testNGMethod.isTest();
  }

  @Override
  public boolean isBeforeMethodConfiguration() {
    return testNGMethod.isBeforeMethodConfiguration();
  }

  @Override
  public boolean isAfterMethodConfiguration() {
    return testNGMethod.isAfterMethodConfiguration();
  }

  @Override
  public boolean isBeforeClassConfiguration() {
    return testNGMethod.isBeforeClassConfiguration();
  }

  @Override
  public boolean isAfterClassConfiguration() {
    return testNGMethod.isAfterClassConfiguration();
  }

  @Override
  public boolean isBeforeSuiteConfiguration() {
    return testNGMethod.isBeforeSuiteConfiguration();
  }

  @Override
  public boolean isAfterSuiteConfiguration() {
    return testNGMethod.isAfterSuiteConfiguration();
  }

  @Override
  public boolean isBeforeTestConfiguration() {
    return testNGMethod.isBeforeTestConfiguration();
  }

  @Override
  public boolean isAfterTestConfiguration() {
    return testNGMethod.isAfterTestConfiguration();
  }

  @Override
  public boolean isBeforeGroupsConfiguration() {
    return testNGMethod.isBeforeGroupsConfiguration();
  }

  @Override
  public boolean isAfterGroupsConfiguration() {
    return testNGMethod.isAfterGroupsConfiguration();
  }

  @Override
  public long getTimeOut() {
    return testNGMethod.getTimeOut();
  }

  @Override
  public void setTimeOut(long timeOut) {
    testNGMethod.setTimeOut(timeOut);
  }

  @Override
  public int getInvocationCount() {
    return testNGMethod.getInvocationCount();
  }

  @Override
  public void setInvocationCount(int count) {
    testNGMethod.setInvocationCount(count);
  }

  @Override
  public int getSuccessPercentage() {
    return testNGMethod.getSuccessPercentage();
  }

  @Override
  public @Nullable String getId() {
    return testNGMethod.getId();
  }

  @Override
  public void setId(String id) {
    testNGMethod.setId(id);
  }

  @Override
  public long getDate() {
    return testNGMethod.getDate();
  }

  @Override
  public void setDate(long date) {
    testNGMethod.setDate(date);
  }

  @Override
  public boolean canRunFromClass(IClass testClass) {
    return testNGMethod.canRunFromClass(testClass);
  }

  @Override
  public boolean isAlwaysRun() {
    return testNGMethod.isAlwaysRun();
  }

  @Override
  public int getThreadPoolSize() {
    return testNGMethod.getThreadPoolSize();
  }

  @Override
  public void setThreadPoolSize(int threadPoolSize) {
    testNGMethod.setThreadPoolSize(threadPoolSize);
  }

  @Override
  public boolean getEnabled() {
    return testNGMethod.getEnabled();
  }

  @Override
  public @Nullable String getDescription() {
    return testNGMethod.getDescription();
  }

  @Override
  public void setDescription(@Nullable String description) {
    testNGMethod.setDescription(description);
  }

  @Override
  public void incrementCurrentInvocationCount() {
    testNGMethod.incrementCurrentInvocationCount();
  }

  @Override
  public int getCurrentInvocationCount() {
    return testNGMethod.getCurrentInvocationCount();
  }

  @Override
  public void setParameterInvocationCount(int n) {
    testNGMethod.setParameterInvocationCount(n);
  }

  @Override
  public int getParameterInvocationCount() {
    return testNGMethod.getParameterInvocationCount();
  }

  @Override
  public void setMoreInvocationChecker(Callable<Boolean> moreInvocationChecker) {
    testNGMethod.setMoreInvocationChecker(moreInvocationChecker);
  }

  @Override
  public boolean hasMoreInvocation() {
    return testNGMethod.hasMoreInvocation();
  }

  @Override
  public ITestNGMethod clone() {
    return testNGMethod.clone();
  }

  @Override
  public @Nullable IRetryAnalyzer getRetryAnalyzer(ITestResult result) {
    return testNGMethod.getRetryAnalyzer(result);
  }

  @Override
  public void setRetryAnalyzerClass(Class<? extends IRetryAnalyzer> clazz) {
    testNGMethod.setRetryAnalyzerClass(clazz);
  }

  @Override
  public Class<? extends IRetryAnalyzer> getRetryAnalyzerClass() {
    return testNGMethod.getRetryAnalyzerClass();
  }

  @Override
  public boolean skipFailedInvocations() {
    return testNGMethod.skipFailedInvocations();
  }

  @Override
  public void setSkipFailedInvocations(boolean skip) {
    testNGMethod.setSkipFailedInvocations(skip);
  }

  @Override
  public long getInvocationTimeOut() {
    return testNGMethod.getInvocationTimeOut();
  }

  @Override
  public boolean ignoreMissingDependencies() {
    return testNGMethod.ignoreMissingDependencies();
  }

  @Override
  public void setIgnoreMissingDependencies(boolean ignore) {
    testNGMethod.setIgnoreMissingDependencies(ignore);
  }

  @Override
  public List<Integer> getInvocationNumbers() {
    return testNGMethod.getInvocationNumbers();
  }

  @Override
  public void setInvocationNumbers(List<Integer> numbers) {
    testNGMethod.setInvocationNumbers(numbers);
  }

  @Override
  public void addFailedInvocationNumber(int number) {
    testNGMethod.addFailedInvocationNumber(number);
  }

  @Override
  public List<Integer> getFailedInvocationNumbers() {
    return testNGMethod.getFailedInvocationNumbers();
  }

  @Override
  public int getPriority() {
    return testNGMethod.getPriority();
  }

  @Override
  public void setPriority(int priority) {
    testNGMethod.setPriority(priority);
  }

  @Override
  public int getInterceptedPriority() {
    return testNGMethod.getInterceptedPriority();
  }

  @Override
  public void setInterceptedPriority(int priority) {
    testNGMethod.setInterceptedPriority(priority);
  }

  @Override
  public @Nullable XmlTest getXmlTest() {
    return testNGMethod.getXmlTest();
  }

  @Override
  public ConstructorOrMethod getConstructorOrMethod() {
    return testNGMethod.getConstructorOrMethod();
  }

  @Override
  public Map<String, String> findMethodParameters(XmlTest test) {
    return testNGMethod.findMethodParameters(test);
  }

  @Override
  public String getQualifiedName() {
    return testNGMethod.getQualifiedName();
  }

  @Override
  public @Nullable UUID getInstanceId() {
    return uuid;
  }

  @Override
  public boolean equals(Object o) {
    return o == this || (o instanceof ITestNGMethod && testNGMethod.equals(o));
  }

  @Override
  public int hashCode() {
    return multiplicationFactor * testNGMethod.hashCode();
  }

  @Override
  public String toString() {
    return testNGMethod.toString();
  }
}
