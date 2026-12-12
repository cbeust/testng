package test.dataprovider.issue3737;

import java.util.stream.Stream;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

public class CloseFailureDataProviderSample {

  public static class ErrorOnClose {
    @DataProvider
    public Stream<Object[]> rows() {
      return Stream.of(new Object[] {1}, new Object[] {2})
          .onClose(
              () -> {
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
                throw new IllegalStateException("close failed");
              });
    }

    @Test(dataProvider = "rows")
    public void first(int i) {}

    @Test
    public void second() {}
  }
}
