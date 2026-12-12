package test.dataprovider.issue3735;

import java.util.Arrays;
import java.util.Iterator;
import java.util.stream.Stream;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

public class WildcardRowDataProviderSample {

  @DataProvider
  public Iterator<? extends Object[]> iteratorOfRows() {
    return Arrays.asList(new Object[] {"Jack", 5}, new Object[] {"Joe", 10}).iterator();
  }

  @Test(dataProvider = "iteratorOfRows")
  public void testIteratorOfRows(String name, int age) {}

  @DataProvider
  public Stream<? extends Object[]> streamOfRows() {
    return Stream.of(new Object[] {"Jack", 5}, new Object[] {"Joe", 10});
  }

  @Test(dataProvider = "streamOfRows")
  public void testStreamOfRows(String name, int age) {}

  @DataProvider
  public Stream<?> streamOfValues() {
    return Stream.of("foo", "bar");
  }

  @Test(dataProvider = "streamOfValues")
  public void testStreamOfValues(String value) {}
}
