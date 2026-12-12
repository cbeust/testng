package test.ignore.issue3726;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;
import org.testng.ITestResult;
import org.testng.TestListenerAdapter;
import org.testng.TestNG;
import org.testng.annotations.Test;
import test.SimpleBaseTest;
import test.ignore.issue3726.free.mid.deep.FreeSample;
import test.ignore.issue3726.lonely.sub.OrphanSample;
import test.ignore.issue3726.pkg.LoadedSample;
import test.ignore.issue3726.pkg.mid.deep.DeepSample;
import test.ignore.issue3726.pkg.mid2.NearSample;

/**
 * GITHUB-3726. An {@code @Ignore} on a package reaches the tests of every sub-package: the search
 * through the parent packages reads each parent package's {@code package-info} on demand, so a
 * parent package in which Java has loaded no class does not end the search. A sub-package tree that
 * carries no {@code @Ignore} anywhere still runs.
 */
public class IssueTest extends SimpleBaseTest {

  /**
   * The ignored package holds a loaded class, so the search finds the package annotation once it
   * steps over the class-free {@code pkg.mid} package between {@code DeepSample} and the ignored
   * package. {@code NearSample} takes the direct route through a loaded parent and is ignored
   * before and after the fix. An ignored method is disabled and reported neither as passed nor as
   * skipped, so the run must report nothing at all.
   */
  @Test(description = "GITHUB-3726")
  public void packageIgnoreReachesSubpackageWhenAMiddlePackageHoldsNoClass() {
    Run run = new Run(LoadedSample.class, DeepSample.class, NearSample.class);
    assertThat(run.passed()).isEmpty();
    assertThat(run.skipped()).isEmpty();
  }

  /**
   * The ignored package holds no class at all, only its {@code package-info}, so even the parent
   * package of {@code OrphanSample} has no loaded {@code Package} object and the search must load
   * the {@code package-info} to find the annotation.
   */
  @Test(description = "GITHUB-3726")
  public void packageIgnoreReachesSubpackageWhenTheIgnoredPackageHoldsNoClass() {
    Run run = new Run(OrphanSample.class);
    assertThat(run.passed()).isEmpty();
    assertThat(run.skipped()).isEmpty();
  }

  /** A sub-package tree without any {@code @Ignore} keeps running through class-free packages. */
  @Test(description = "GITHUB-3726")
  public void subpackageTreeWithoutAnyIgnoreStillRuns() {
    Run run = new Run(FreeSample.class);
    assertThat(run.passed()).containsExactly("FreeSample.freeTest");
    assertThat(run.skipped()).isEmpty();
  }

  /** Runs the given classes and keeps the names of the passed and skipped test methods. */
  private static final class Run {

    private final TestListenerAdapter results = new TestListenerAdapter();

    private Run(Class<?>... classes) {
      TestNG testng = create(classes);
      testng.addListener(results);
      testng.run();
    }

    private List<String> passed() {
      return names(results.getPassedTests());
    }

    private List<String> skipped() {
      return names(results.getSkippedTests());
    }

    private static List<String> names(Collection<ITestResult> results) {
      return results.stream()
          .map(
              result ->
                  result.getMethod().getTestClass().getRealClass().getSimpleName()
                      + "."
                      + result.getMethod().getMethodName())
          .collect(Collectors.toList());
    }
  }
}
