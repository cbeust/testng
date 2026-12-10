package org.testng.internal;

import java.util.Collection;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.testng.IResultMap;
import org.testng.ITestNGMethod;
import org.testng.ITestResult;
import org.testng.collections.Objects;

/**
 * Holds the test results of one kind, for example the passed tests of a {@code <test>}. More than
 * one thread can use it at the same time.
 *
 * <p>{@link #getAllResults()} returns the set itself, not a copy. {@link
 * #getResults(ITestNGMethod)} reads each result to find those of one method.
 */
public class ResultMap implements IResultMap {

  private final Set<ITestResult> results = ConcurrentHashMap.newKeySet();

  @Override
  public void addResult(ITestResult result) {
    results.add(result);
  }

  @Override
  public Set<ITestResult> getResults(ITestNGMethod method) {
    return results.stream()
        .filter(result -> method.equals(result.getMethod()))
        .collect(Collectors.toSet());
  }

  @Override
  public void removeResult(ITestNGMethod m) {
    Set<ITestResult> toRemove = getResults(m);
    results.removeAll(toRemove);
  }

  @Override
  public void removeResult(ITestResult r) {
    results.remove(r);
  }

  @Override
  public Set<ITestResult> getAllResults() {
    return results;
  }

  @Override
  public int size() {
    return results.size();
  }

  @Override
  public Collection<ITestNGMethod> getAllMethods() {
    return results.stream().map(ITestResult::getMethod).collect(Collectors.toSet());
  }

  @Override
  public String toString() {
    return Objects.toStringHelper(getClass()).add("map", results).toString();
  }
}
