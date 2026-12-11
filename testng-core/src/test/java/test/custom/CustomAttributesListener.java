package test.custom;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.testng.IInvokedMethod;
import org.testng.IInvokedMethodListener;
import org.testng.ITestResult;
import org.testng.annotations.CustomAttribute;

public class CustomAttributesListener implements IInvokedMethodListener {

  // The invocations of a method with a threadPoolSize call afterInvocation from several threads
  private final List<CustomAttribute> attributes = new CopyOnWriteArrayList<>();
  private final List<CustomAttribute[]> attributesOfSuccessfulInvocations =
      new CopyOnWriteArrayList<>();

  @Override
  public void afterInvocation(IInvokedMethod method, ITestResult testResult) {
    this.attributes.addAll(Arrays.asList(method.getTestMethod().getAttributes()));
    if (method.isTestMethod() && testResult.isSuccess()) {
      attributesOfSuccessfulInvocations.add(testResult.getMethod().getAttributes());
    }
  }

  public List<CustomAttribute> getAttributes() {
    return Collections.unmodifiableList(attributes);
  }

  /** The custom attributes that the result of each successful test invocation reports. */
  public List<CustomAttribute[]> getAttributesOfSuccessfulInvocations() {
    return Collections.unmodifiableList(attributesOfSuccessfulInvocations);
  }
}
