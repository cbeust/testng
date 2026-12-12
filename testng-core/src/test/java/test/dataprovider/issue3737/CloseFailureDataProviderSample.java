package test.dataprovider.issue3737;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

public class CloseFailureDataProviderSample {

  /** Counts the calls to the close handlers below. */
  public static final AtomicInteger CLOSE_CALLS = new AtomicInteger();

  public static class ErrorOnClose {
    @DataProvider
    public Stream<Object[]> rows() {
      return Stream.of(new Object[] {1}, new Object[] {2})
          .onClose(
              () -> {
                CLOSE_CALLS.incrementAndGet();
                throw new AssertionError("close failed");
              });
    }

    @Test(dataProvider = "rows")
    public void first(int i) {}

    @Test
    public void second() {}
  }

  public static class ExceptionOnClose {
    @DataProvider
    public Stream<Object[]> rows() {
      return Stream.of(new Object[] {1}, new Object[] {2})
          .onClose(
              () -> {
                CLOSE_CALLS.incrementAndGet();
                throw new IllegalStateException("close failed");
              });
    }

    @Test(dataProvider = "rows")
    public void first(int i) {}

    @Test
    public void second() {}
  }

  public static class FatalErrorOnClose {
    @DataProvider
    public Stream<Object[]> rows() {
      return Stream.of(new Object[] {1}, new Object[] {2})
          .onClose(
              () -> {
                CLOSE_CALLS.incrementAndGet();
                throw new OutOfMemoryError("simulated by a close handler");
              });
    }

    @Test(dataProvider = "rows")
    public void first(int i) {}

    @Test
    public void second() {}
  }
}
