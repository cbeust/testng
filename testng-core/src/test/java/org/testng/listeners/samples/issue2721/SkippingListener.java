package org.testng.listeners.samples.issue2721;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.testng.ITestListener;
import org.testng.ITestResult;
import org.testng.SkipException;

/** Skips listenerSkipsThisOne from onTestStart, as the listener of GITHUB-2721 does. */
public class SkippingListener implements ITestListener {

  private final List<String> started = Collections.synchronizedList(new ArrayList<>());

  @Override
  public void onTestStart(ITestResult result) {
    started.add(result.getName());
    if (result.getName().equals("listenerSkipsThisOne")) {
      throw new SkipException("Skipped by the listener");
    }
  }

  public List<String> started() {
    return started;
  }
}
