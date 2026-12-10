package org.testng.internal.invokers;

import static java.util.concurrent.CompletableFuture.allOf;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinTask;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.testng.IParameterResolver;
import org.testng.ITestContext;
import org.testng.ITestResult;
import org.testng.TestNGException;
import org.testng.collections.CollectionUtils;
import org.testng.internal.IConfiguration;
import org.testng.internal.ObjectBag;
import org.testng.internal.Parameters;
import org.testng.internal.invokers.ITestInvoker.FailureContext;
import org.testng.internal.reflect.MethodMatcherException;
import org.testng.internal.thread.Async;
import org.testng.internal.thread.TestNGThreadFactory;
import org.testng.internal.thread.ThreadUtil;
import org.testng.xml.XmlSuite;

public class MethodRunner implements IMethodRunner {

  @Override
  public List<ITestResult> runInSequence(
      TestMethodArguments arguments,
      ITestInvoker testInvoker,
      ITestContext context,
      AtomicInteger invocationCount,
      FailureContext failure,
      Iterator<Object @Nullable []> allParamValues,
      boolean skipFailedInvocationCounts) {
    List<ITestResult> result = new ArrayList<>();
    // The caller keeps this context for the next invocations of the method, so every failure of
    // this one has to end up in it, the failures of a retry included.
    FailureContext owner = failure;
    // Read once: the accessor sorts the resolvers, and every row would otherwise re-sort them.
    Collection<IParameterResolver> resolvers = testInvoker.getParameterResolvers();
    int parametersIndex = 0;
    for (Object @Nullable [] next : CollectionUtils.asIterable(allParamValues)) {
      if (next == null) {
        // skipped value
        parametersIndex++;
        continue;
      }
      Object[] row = next;
      Object[] parameterValues;
      try {
        parameterValues =
            Parameters.injectParameters(row, arguments.getTestMethod(), context, resolvers);
      } catch (MethodMatcherException mismatch) {
        // A sequential provider still stops at the first row that does not fit.
        throw mismatch;
      } catch (TestNGException resolverFailed) {
        // A resolver that throws fails this row and the later rows still run.
        result.add(
            testInvoker.failRowThatDoesNotFit(arguments.getTestMethod(), row, resolverFailed));
        parametersIndex++;
        continue;
      }

      List<ITestResult> tmpResults = new ArrayList<>();
      int tmpResultsIndex = -1;
      TestMethodArguments tmArguments =
          new TestMethodArguments.Builder()
              .usingArguments(arguments)
              .withParameterValues(parameterValues)
              .withParametersIndex(parametersIndex)
              .build();
      try {
        ITestResult tmpResult =
            testInvoker.invokeTestMethod(tmArguments, context.getSuite().getXmlSuite(), failure);
        tmpResults.add(tmpResult);
        tmpResultsIndex++;
      } finally {
        boolean lastSuccess = false;
        if (tmpResultsIndex >= 0) {
          lastSuccess = tmpResults.get(tmpResultsIndex).getStatus() == ITestResult.SUCCESS;
        }
        if (failure.instances.isEmpty() || lastSuccess) {
          result.addAll(tmpResults);
        } else {
          List<ITestResult> retryResults = new ArrayList<>();
          FailureContext retried =
              testInvoker.retryFailed(tmArguments, retryResults, failure.count.get(), context);
          owner.count.set(retried.count.get());
          // The rows that follow count in the context of the caller as well. They used to run
          // with the context of the retry, and their failures were lost for the next invocations.
          failure = owner.withoutInstances();
          result.addAll(retryResults);
        }

        // If we have a failure, skip all the
        // other invocationCounts
        result.addAll(
            testInvoker.cancelRemainingInvocations(
                tmArguments.getTestMethod(),
                invocationCount,
                failure.count.get(),
                skipFailedInvocationCounts,
                parameterValues,
                System.currentTimeMillis()));
      } // end finally
      parametersIndex++;
    }
    return result;
  }

  @Override
  public List<ITestResult> runInParallel(
      TestMethodArguments arguments,
      ITestInvoker testInvoker,
      ITestContext context,
      AtomicInteger invocationCount,
      FailureContext failure,
      Iterator<Object @Nullable []> allParamValues,
      boolean skipFailedInvocationCounts) {
    XmlSuite suite = context.getSuite().getXmlSuite();
    ObjectBag objectBag = ObjectBag.getInstance(context.getSuite());
    boolean reUse = suite.isShareThreadPoolForDataProviders() || suite.useGlobalThreadPool();

    ExecutorService service = getOrCreate(reUse, suite, objectBag, testInvoker.getConfiguration());

    List<TestMethodWithDataProviderMethodWorker> workers = new ArrayList<>();
    // Read once: the accessor sorts the resolvers, and every row would otherwise re-sort them.
    Collection<IParameterResolver> resolvers = testInvoker.getParameterResolvers();
    int parametersIndex = 0;
    for (Object @Nullable [] next : CollectionUtils.asIterable(allParamValues)) {
      if (next == null) {
        // skipped value
        parametersIndex++;
        continue;
      }
      // Deferred to the worker: the row is matched, and its owned parameters resolved, on the
      // thread that will invoke the method, not here where every row would be built at once.
      Object[] row = next;
      workers.add(
          new TestMethodWithDataProviderMethodWorker(
              testInvoker,
              arguments.getTestMethod(),
              parametersIndex,
              row,
              () -> Parameters.injectParameters(row, arguments.getTestMethod(), context, resolvers),
              arguments.getInstance(),
              arguments.getParameters(),
              arguments.getTestClass(),
              arguments.getBeforeMethods(),
              arguments.getAfterMethods(),
              arguments.getGroupMethods(),
              context,
              skipFailedInvocationCounts,
              invocationCount,
              failure.count.get(),
              failure.counter));
      // testng387: increment the param index in the bag.
      parametersIndex += 1;
    }

    try {
      if (service instanceof ForkJoinPool) {
        return runWithWorkStealing((ForkJoinPool) service, workers);
      }
      return runAsync(service, workers);
    } finally {
      if (!reUse) {
        service.shutdown();
      }
    }
  }

  /**
   * Runs the data-rows on the shared, global {@link ForkJoinPool}. The data-driven test method that
   * triggers this executes on a worker of that very same pool, so joining the per-row {@link
   * ForkJoinTask}s makes the calling worker actively help run the still-pending rows
   * (work-stealing) instead of parking a pooled thread while it waits. That keeps the pool busy -
   * rather than only {@code (thread-count - number-of-data-driven-tests)} threads - so the
   * effective parallelism no longer degrades as more data-driven tests are added, and the pool can
   * never be dead-locked by parked workers. See GITHUB-3242.
   */
  private static List<ITestResult> runWithWorkStealing(
      ForkJoinPool pool, List<TestMethodWithDataProviderMethodWorker> workers) {
    List<ForkJoinTask<List<ITestResult>>> tasks = new ArrayList<>(workers.size());
    for (TestMethodWithDataProviderMethodWorker worker : workers) {
      tasks.add(pool.submit(worker));
    }
    // First, wait for the whole batch to finish. quietlyJoin() blocks (helping via work-stealing)
    // but never throws, so one failing row cannot stop us waiting for the rest - once this loop
    // ends every row has completed and none is left running. This mirrors the async path's all-of
    // semantics. See GITHUB-3242.
    //
    // Join the newest row first. The rows sit in this worker's own queue, and the other workers
    // steal from its oldest end. Joining the oldest row first makes JDK 17's ForkJoinPool remove
    // it from that end and shift every later row down one slot, during which a worker woken to
    // steal can see the queue as empty and go back to sleep. Nothing wakes it again, so this
    // worker ends up running every row on its own. Joining from the newest end never touches the
    // slots the other workers read. See GITHUB-3440.
    for (int i = tasks.size() - 1; i >= 0; i--) {
      tasks.get(i).quietlyJoin();
    }
    // Now that every row has finished, collect the results. join() here only reports an
    // already-computed outcome: it returns the result, or re-throws the first failure (exactly as
    // the async path did) without leaving any sibling row still running.
    List<ITestResult> results = new ArrayList<>();
    for (ForkJoinTask<List<ITestResult>> task : tasks) {
      results.addAll(task.join());
    }
    return results;
  }

  /**
   * Runs the data-rows on a regular (non {@link ForkJoinPool}) {@link ExecutorService}, i.e. a
   * dedicated data-provider thread-pool that is distinct from the one running the test methods.
   */
  private static List<ITestResult> runAsync(
      ExecutorService service, List<TestMethodWithDataProviderMethodWorker> workers) {
    List<CompletableFuture<List<ITestResult>>> all = new ArrayList<>(workers.size());
    for (TestMethodWithDataProviderMethodWorker worker : workers) {
      all.add(Async.run(worker, service));
    }

    // Wait for the data-rows to finish and then collect their results, preserving submission order.
    CompletableFuture<Void> combined = allOf(all.toArray(new CompletableFuture[0]));
    return combined
        .thenApply(
            ignored ->
                all.stream()
                    .map(CompletableFuture::join)
                    .flatMap(Collection::stream)
                    .collect(Collectors.toList()))
        .join();
  }

  private static ExecutorService getOrCreate(
      boolean reUse, XmlSuite suite, ObjectBag objectBag, IConfiguration configuration) {
    if (reUse && suite.useGlobalThreadPool()) {
      // Reuse the single common pool that is shared with the regular test-method execution
      // (normally already created by TestTaskExecutor via the same factory method). Running the
      // data-rows on it lets the data-driven method worker help execute them via work-stealing
      // (see runWithWorkStealing) rather than parking and starving the pool. See GITHUB-3242.
      return (ExecutorService)
          objectBag.createIfRequired(
              ExecutorService.class,
              () ->
                  configuration
                      .getExecutorServiceFactory()
                      .createGlobalThreadPool(
                          suite.getThreadCount(), ThreadUtil.THREAD_NAME + "-test"));
    }
    // Dedicated data-provider pool (shared across the suite when isShareThreadPoolForDataProviders
    // is set, otherwise per data-driven method). Built through the configured factory so a custom
    // -threadpoolfactoryclass is honoured here too, matching TestTaskExecutor and ThreadUtil.
    int dataProviderThreadCount = suite.getDataProviderThreadCount();
    Supplier<Object> supplier =
        () ->
            configuration
                .getExecutorServiceFactory()
                .create(
                    dataProviderThreadCount,
                    dataProviderThreadCount,
                    0L,
                    TimeUnit.MILLISECONDS,
                    new LinkedBlockingQueue<>(),
                    threadFactory());
    if (reUse) {
      return (ExecutorService) objectBag.createIfRequired(ExecutorService.class, supplier);
    }
    return (ExecutorService) supplier.get();
  }

  private static ThreadFactory threadFactory() {
    return new TestNGThreadFactory("PoolService");
  }
}
