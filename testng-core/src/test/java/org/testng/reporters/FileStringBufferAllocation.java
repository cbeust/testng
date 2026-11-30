package org.testng.reporters;

import com.sun.management.ThreadMXBean;
import java.io.Writer;
import java.lang.management.ManagementFactory;

/**
 * Prints how many bytes {@link FileStringBuffer#toWriter(Writer)} allocates for a buffer that never
 * spilled (GITHUB-3628).
 *
 * <p>Run it with {@code ./gradlew :testng-core:measureFileStringBufferAllocation} on each revision
 * to compare, with the same JDK. It asserts nothing and {@code check} does not run it, because the
 * counts depend on the JVM. Each count is the lowest of 200 runs that follow 20 warm-up runs, read
 * from the allocation counter of the current thread. The destination keeps nothing, so a count is
 * what {@code toWriter} allocates itself.
 *
 * <p>A revision older than this class has no such task. To measure one, run the task on a newer
 * revision with the older {@code FileStringBuffer.java} in place, plus the {@code WRITE_CHUNK}
 * constant if it lacks one, since {@code FileStringBufferTest} needs it to compile.
 */
public final class FileStringBufferAllocation {

  private static final int WARM_UP_RUNS = 20;
  private static final int MEASURED_RUNS = 200;

  private FileStringBufferAllocation() {}

  public static void main(String[] args) {
    // The HotSpot extension of the standard bean. `testhelper.PerformanceUtils` reaches the same
    // counter through reflection, but on JDK 25 its `canMeasureAllocatedMemory()` returns false.
    Object bean = ManagementFactory.getThreadMXBean();
    if (!(bean instanceof ThreadMXBean)
        || !((ThreadMXBean) bean).isThreadAllocatedMemorySupported()) {
      System.out.println("This JVM does not count the bytes a thread allocates.");
      return;
    }
    ThreadMXBean threads = (ThreadMXBean) bean;
    // Whether the count is on by default depends on the JVM. A count that is off reads -1 before
    // and after, which would print a difference of 0.
    threads.setThreadAllocatedMemoryEnabled(true);
    System.out.println("Bytes that toWriter allocates for a buffer that never spilled:");
    for (int size : new int[] {8_192, 50_000, 99_999, 150_000}) {
      print(threads, FileStringBuffer.MAX, size, 'x');
    }
    // A character outside Latin-1 makes the builder store two bytes for each character.
    print(threads, FileStringBuffer.MAX, 150_000, 'ж');
    // A large `maxCharacters` lets the builder hold far more before it spills.
    print(threads, 2_000_000, 1_000_000, 'x');
  }

  private static void print(ThreadMXBean threads, int maxCharacters, int size, char filler) {
    System.out.printf(
        "  maxCharacters %,9d, %,9d characters (U+%04X): %,11d bytes%n",
        maxCharacters, size, (int) filler, lowest(threads, maxCharacters, size, filler));
  }

  private static long lowest(ThreadMXBean threads, int maxCharacters, int size, char filler) {
    long thread = Thread.currentThread().getId();
    long lowest = Long.MAX_VALUE;
    for (int run = 0; run < WARM_UP_RUNS + MEASURED_RUNS; run++) {
      FileStringBuffer buffer = inMemory(maxCharacters, size, filler);
      Writer destination = new DiscardingWriter();
      long before = threads.getThreadAllocatedBytes(thread);
      buffer.toWriter(destination);
      long allocated = threads.getThreadAllocatedBytes(thread) - before;
      if (run >= WARM_UP_RUNS) {
        lowest = Math.min(lowest, allocated);
      }
    }
    return lowest;
  }

  /** Returns a buffer that holds {@code size} copies of {@code filler} and has not spilled. */
  private static FileStringBuffer inMemory(int maxCharacters, int size, char filler) {
    FileStringBuffer buffer = new FileStringBuffer(maxCharacters);
    // A string shorter than FileStringBuffer.MAX goes to the builder, not to the file.
    String piece = String.valueOf(filler).repeat(FileStringBuffer.MAX - 1);
    int upToThreshold = Math.min(size, maxCharacters);
    for (int appended = 0; appended < upToThreshold; ) {
      int count = Math.min(piece.length(), upToThreshold - appended);
      buffer.append(piece.substring(0, count));
      appended += count;
    }
    if (size > upToThreshold) {
      buffer.append(String.valueOf(filler).repeat(size - upToThreshold));
    }
    if (buffer.getInMemorySize() != size) {
      throw new IllegalStateException("The buffer spilled at " + size + " characters");
    }
    return buffer;
  }

  /** Keeps nothing, so a count leaves out what a real destination would allocate. */
  private static final class DiscardingWriter extends Writer {
    @Override
    public void write(char[] characters, int offset, int length) {}

    @Override
    public void flush() {}

    @Override
    public void close() {}
  }
}
