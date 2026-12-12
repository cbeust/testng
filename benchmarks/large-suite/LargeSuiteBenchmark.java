import java.lang.management.ManagementFactory;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;
import org.testng.IAnnotationTransformer;
import org.testng.ITestContext;
import org.testng.IInvokedMethod;
import org.testng.IInvokedMethodListener;
import org.testng.ITestListener;
import org.testng.ITestResult;
import org.testng.TestNG;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Factory;
import org.testng.annotations.ITestAnnotation;
import org.testng.annotations.Test;

/** Standalone, deterministic invocation-count workload for TestNG #3656. */
public final class LargeSuiteBenchmark {
  private static int size;

  public static final class Plain {
    @Test
    public void invocation() {}
  }

  public static final class FactorySource {
    @Factory
    public Object[] instances() {
      Object[] result = new Object[size];
      for (int i = 0; i < size; i++) {
        result[i] = new FactoryCase();
      }
      return result;
    }
  }

  public static final class FactoryCase {
    @Test
    public void invocation() {}
  }

  public static final class DataSource {
    @DataProvider(name = "rows")
    public Iterator<Object[]> rows() {
      return new Iterator<Object[]>() {
        private int index;
        @Override public boolean hasNext() { return index < size; }
        @Override public Object[] next() { return new Object[] {index++}; }
      };
    }

    @Test(dataProvider = "rows")
    public void invocation(int index) {
      if (index < 0 || index >= size) throw new AssertionError(index);
    }
  }

  private static final class Counts implements ITestListener, IInvokedMethodListener {
    final AtomicInteger passed = new AtomicInteger();
    final AtomicInteger failed = new AtomicInteger();
    final AtomicInteger skipped = new AtomicInteger();
    final AtomicLong contextReady = new AtomicLong();
    final AtomicInteger methodEntries = new AtomicInteger();
    final AtomicLong first = new AtomicLong();
    final AtomicLong last = new AtomicLong();

    @Override public void onStart(ITestContext context) {
      methodEntries.set(context.getAllTestMethods().length);
      contextReady.compareAndSet(0, System.nanoTime());
    }
    @Override public void beforeInvocation(IInvokedMethod method, ITestResult result) {
      if (method.isTestMethod()) first.compareAndSet(0, System.nanoTime());
    }
    @Override public void afterInvocation(IInvokedMethod method, ITestResult result) {
      if (method.isTestMethod()) last.set(System.nanoTime());
    }
    @Override public void onTestSuccess(ITestResult result) { passed.incrementAndGet(); }
    @Override public void onTestFailure(ITestResult result) { failed.incrementAndGet(); }
    @Override public void onTestSkipped(ITestResult result) { skipped.incrementAndGet(); }
  }

  public static void main(String[] args) throws Exception {
    if (args.length != 4) throw new IllegalArgumentException("size plain|factory|data output-dir reports:true|false");
    size = Integer.parseInt(args[0]);
    if (size < 1 || size > 100_000) throw new IllegalArgumentException("size must be 1..100000");
    String kind = args[1];
    Path output = Path.of(args[2]).toAbsolutePath();
    if (Files.exists(output)) throw new IllegalArgumentException("Output already exists: " + output);
    Files.createDirectories(output);
    boolean reports = Boolean.parseBoolean(args[3]);

    TestNG testng = new TestNG();
    testng.setVerbose(0);
    testng.setUseDefaultListeners(reports);
    testng.setOutputDirectory(output.toString());
    Class<?> workload;
    switch (kind) {
      case "plain": workload = Plain.class; break;
      case "factory": workload = FactorySource.class; break;
      case "data": workload = DataSource.class; break;
      default: throw new IllegalArgumentException("Unknown workload: " + kind);
    }
    Counts counts = new Counts();
    testng.addListener(counts);
    if ("plain".equals(kind)) {
      testng.addListener((IAnnotationTransformer) new IAnnotationTransformer() {
        @Override public void transform(ITestAnnotation annotation, Class testClass,
            Constructor constructor, Method method) {
          if (method != null && method.getDeclaringClass() == Plain.class)
            annotation.setInvocationCount(size);
        }
      });
    }
    testng.setTestClasses(new Class<?>[] {workload});

    AtomicLong peakHeap = new AtomicLong();
    Thread sample = new Thread(() -> {
      while (!Thread.currentThread().isInterrupted()) {
        long used = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed();
        peakHeap.accumulateAndGet(used, Math::max);
        try { Thread.sleep(20); } catch (InterruptedException done) { break; }
      }
    }, "benchmark-heap-sampler");
    sample.setDaemon(true);
    sample.start();
    long start = System.nanoTime();
    try { testng.run(); } finally { sample.interrupt(); sample.join(); }
    long end = System.nanoTime();
    if (counts.contextReady.get() < start || counts.first.get() < counts.contextReady.get()
        || counts.last.get() < counts.first.get()) {
      throw new IllegalStateException("TestNG lifecycle boundaries were not observed in order");
    }
    peakHeap.accumulateAndGet(ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed(), Math::max);
    long bytes;
    try (Stream<Path> files = Files.walk(output)) {
      bytes = files.filter(Files::isRegularFile).mapToLong(p -> {
        try { return Files.size(p); } catch (Exception e) { throw new RuntimeException(e); }
      }).sum();
    }
    String result = "scale=" + size + ",kind=" + kind + ",reports=" + reports
        + ",passed=" + counts.passed + ",failed=" + counts.failed + ",skipped=" + counts.skipped
        + ",method_entries=" + counts.methodEntries
        + ",pre_context_ms=" + (counts.contextReady.get() - start) / 1_000_000.0
        + ",context_to_first_ms=" + (counts.first.get() - counts.contextReady.get()) / 1_000_000.0
        + ",pre_first_ms=" + (counts.first.get() - start) / 1_000_000.0
        + ",invocation_window_ms=" + (counts.last.get() - counts.first.get()) / 1_000_000.0
        + ",post_last_ms=" + (end - counts.last.get()) / 1_000_000.0
        + ",total_ms=" + (end - start) / 1_000_000.0
        + ",peak_heap_bytes=" + peakHeap.get() + ",report_bytes=" + bytes
        + ",jdk=" + System.getProperty("java.runtime.version")
        + ",processors=" + Runtime.getRuntime().availableProcessors();
    System.out.println("BENCHMARK " + result);
    Files.writeString(output.resolve("result.txt"), result + System.lineSeparator());
    if (counts.passed.get() != size || counts.failed.get() != 0
        || counts.skipped.get() != 0 || testng.hasFailure()) throw new AssertionError(result);
  }
}
