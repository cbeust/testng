package org.testng.reporters;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.StringWriter;
import java.io.Writer;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

/**
 * What a buffer gives back, whether or not it spilled to its temporary file.
 *
 * <p>Both readers are checked on every shape, because they read the file back differently -- {@code
 * toString} through {@code Files.readAllBytes}, {@code toWriter} through a {@code FileReader} --
 * and the reporters use one or the other depending on the caller.
 */
public class FileStringBufferTest {

  /**
   * The size at which an appended string bypasses the in-memory builder and is written to the file
   * directly -- the condition is {@code s.length() < MAX}, so this length already goes to the file
   * and one character less does not. It is FileStringBuffer's own MAX, which is not the flush
   * threshold the constructor takes.
   */
  private static final int DIRECT_TO_FILE = 100_000;

  private static final String TEN = "0123456789";

  @Test(description = "GITHUB-3508")
  public void contentStaysInMemoryUntilItActuallySpills() {
    FileStringBuffer buffer = new FileStringBuffer(5);
    assertThat(buffer.getInMemorySize()).isZero();

    buffer.append("12345");
    assertThat(buffer.getInMemorySize()).isEqualTo(5);
    buffer.append("6");
    assertThat(buffer.getInMemorySize()).isEqualTo(6);
    assertThat(buffer.toString()).isEqualTo("123456");

    buffer.append("tail");
    assertThat(buffer.getInMemorySize()).isEqualTo(-1);
    assertThat(buffer.toString()).isEqualTo("123456tail");
    assertThat(buffer.getInMemorySize()).isEqualTo(-1);
  }

  @DataProvider
  public Object[][] residentPanelSizes() {
    return new Object[][] {{DIRECT_TO_FILE - 1}, {DIRECT_TO_FILE}, {DIRECT_TO_FILE + 1}};
  }

  @Test(dataProvider = "residentPanelSizes", description = "GITHUB-3508")
  public void foldingAnInMemoryBufferDoesNotForceADirectSpill(int size) {
    String content = "x".repeat(size);
    FileStringBuffer source = new FileStringBuffer();
    source.append(content.substring(0, size / 2));
    source.append(content.substring(size / 2));
    assertThat(source.getInMemorySize()).isEqualTo(size);
    FileStringBuffer monitored = mock(FileStringBuffer.class, delegatesTo(source));
    if (size >= DIRECT_TO_FILE) {
      doThrow(new AssertionError("A large resident buffer must go straight to its writer"))
          .when(monitored)
          .toString();
    }
    FileStringBuffer target = new FileStringBuffer();

    new XMLStringBuffer(target, "").addBuffer(new XMLStringBuffer(monitored, ""));

    if (size < DIRECT_TO_FILE) {
      verify(monitored, never()).toWriter(any(Writer.class));
    } else {
      verify(monitored).toWriter(any(Writer.class));
    }

    assertThat(target.getInMemorySize()).isEqualTo(size);
    assertThat(target.toString()).isEqualTo(content);
    assertThat(source.getInMemorySize()).isEqualTo(size);
  }

  @DataProvider
  public Object[][] inMemoryContents() {
    int chunk = FileStringBuffer.WRITE_CHUNK;
    // The threshold of new FileStringBuffer().
    int threshold = FileStringBuffer.MAX;
    return new Object[][] {
      {threshold, 0},
      {threshold, 1},
      {threshold, chunk - 1},
      {threshold, chunk},
      {threshold, chunk + 1},
      {threshold, 2 * chunk + 1},
      {threshold, threshold},
      {threshold, threshold + 1},
      // The most the builder holds: the threshold, then one string too short to go to the file.
      {threshold, threshold + DIRECT_TO_FILE - 1},
      // A large `maxCharacters` lets the builder hold far more before it spills.
      {10 * threshold, 5 * threshold},
    };
  }

  @Test(dataProvider = "inMemoryContents", description = "GITHUB-3628")
  public void aBufferThatNeverSpilledIsWrittenOutInChunks(int maxCharacters, int size) {
    String content = numbered(size);
    FileStringBuffer buffer = inMemory(maxCharacters, content);
    RecordingWriter destination = new RecordingWriter(0);

    buffer.toWriter(destination);

    List<Integer> chunks = new ArrayList<>();
    for (int start = 0; start < size; start += FileStringBuffer.WRITE_CHUNK) {
      chunks.add(Math.min(FileStringBuffer.WRITE_CHUNK, size - start));
    }
    assertThat(destination.received.toString()).isEqualTo(content);
    assertThat(destination.writes).containsExactlyElementsOf(chunks);
    assertThat(destination.closed).as("the destination is still open").isTrue();
    assertThat(buffer.getInMemorySize()).isEqualTo(size);
    assertThat(buffer.toString()).isEqualTo(content);
  }

  @Test(description = "GITHUB-3628")
  public void aSurrogatePairSplitBetweenTwoWritesStaysWholeInTheFilteredDocument() {
    // The pair starts in the last character of the first write. addBuffer streams a source of this
    // size through XmlCharFilteringWriter, which holds the high surrogate back for the next write.
    String head = "a".repeat(FileStringBuffer.WRITE_CHUNK - 1) + SUPPLEMENTARY;
    String tail = "b".repeat(DIRECT_TO_FILE);
    FileStringBuffer source = inMemory(FileStringBuffer.MAX, head + "\u0001" + tail);
    FileStringBuffer target = new FileStringBuffer();

    new XMLStringBuffer(target, "").addBuffer(new XMLStringBuffer(source, ""));

    // U+0001 is not allowed in XML 1.0, so the filter drops it.
    assertThat(target.toString()).isEqualTo(head + tail);
  }

  @Test(description = "GITHUB-3628")
  public void aWriteThatFailsPartWayStopsTheCopyAndClosesTheDestination() {
    // The destination is closed after a failed write too, as after a copy that succeeds. Before,
    // it stayed open unless the failed write was the last one.
    FileStringBuffer buffer =
        inMemory(FileStringBuffer.MAX, numbered(3 * FileStringBuffer.WRITE_CHUNK));
    RecordingWriter destination = new RecordingWriter(2);

    assertThatThrownBy(() -> buffer.toWriter(destination))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("A buffer could not be written out")
        .hasRootCauseMessage("write 2 fails");
    assertThat(destination.writes)
        .containsExactly(FileStringBuffer.WRITE_CHUNK, FileStringBuffer.WRITE_CHUNK);
    assertThat(destination.closed).as("the destination is still open").isTrue();
  }

  @Test(description = "GITHUB-3628")
  public void aCloseThatFailsAfterAFailedWriteIsSuppressedByTheWriteFailure() {
    // The write failure says what went wrong; the close failure only follows from it.
    FileStringBuffer buffer =
        inMemory(FileStringBuffer.MAX, numbered(3 * FileStringBuffer.WRITE_CHUNK));
    RecordingWriter destination = new RecordingWriter(2, true);

    assertThatThrownBy(() -> buffer.toWriter(destination))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("A buffer could not be written out")
        .cause()
        .isInstanceOf(IOException.class)
        .hasMessage("write 2 fails")
        .hasSuppressedException(new IOException("close fails"));
    assertThat(destination.writes)
        .containsExactly(FileStringBuffer.WRITE_CHUNK, FileStringBuffer.WRITE_CHUNK);
    assertThat(destination.closed).as("the destination was not asked to close").isTrue();
  }

  /** Increasing numbers, so a chunk that is written twice or out of order changes the text. */
  private static String numbered(int size) {
    StringBuilder text = new StringBuilder(size + 8);
    for (int i = 0; text.length() < size; i++) {
      text.append(i).append(',');
    }
    return text.substring(0, size);
  }

  /**
   * Returns a buffer that holds {@code content} and has not spilled.
   *
   * <p>The builder spills on an append that finds it over {@code maxCharacters}. The last append
   * can therefore take it past that size.
   */
  private static FileStringBuffer inMemory(int maxCharacters, String content) {
    FileStringBuffer buffer = new FileStringBuffer(maxCharacters);
    int upToThreshold = Math.min(content.length(), maxCharacters);
    for (int start = 0; start < upToThreshold; start += DIRECT_TO_FILE - 1) {
      buffer.append(content.substring(start, Math.min(start + DIRECT_TO_FILE - 1, upToThreshold)));
    }
    buffer.append(content.substring(upToThreshold));
    assertThat(buffer.getInMemorySize()).as("the fixture spilled").isEqualTo(content.length());
    return buffer;
  }

  @Test
  public void aBufferThatNeverFilledUpGivesItsContentBack() {
    FileStringBuffer buffer = new FileStringBuffer(100);
    buffer.append(TEN);

    assertThat(buffer.toString()).isEqualTo(TEN);
    assertThat(written(buffer)).isEqualTo(TEN);
  }

  @Test
  public void aBufferThatFilledUpSeveralTimesGivesItsContentBack() {
    // A threshold of five characters, so each append but the first flushes what came before it.
    FileStringBuffer buffer = new FileStringBuffer(5);
    buffer.append(TEN);
    buffer.append(TEN);
    buffer.append(TEN);

    assertThat(buffer.toString()).isEqualTo(TEN + TEN + TEN);
    assertThat(written(buffer)).isEqualTo(TEN + TEN + TEN);
  }

  @Test
  public void aStringAtTheDirectToFileSizeIsGivenBackWholeAfterASmallerOne() {
    String large = TEN.repeat(DIRECT_TO_FILE / TEN.length());
    FileStringBuffer buffer = new FileStringBuffer(5);
    buffer.append(TEN);
    buffer.append(large);

    assertThat(buffer.toString()).isEqualTo(TEN + large);
    assertThat(written(buffer)).isEqualTo(TEN + large);
  }

  @Test
  public void aStringAtTheDirectToFileSizeIsGivenBackWholeWhenItComesFirst() {
    // The file is created as this buffer spills, and nothing had spilled yet: appending a string
    // this size first went straight to a file that had not been created, and threw a
    // NullPointerException out of a public method.
    String large = TEN.repeat(DIRECT_TO_FILE / TEN.length());
    FileStringBuffer buffer = new FileStringBuffer(5);
    buffer.append(large);

    assertThat(buffer.getInMemorySize()).isEqualTo(-1);
    assertThat(buffer.toString()).isEqualTo(large);
    assertThat(written(buffer)).isEqualTo(large);
  }

  @Test
  public void aStringJustBelowTheDirectToFileSizeIsGivenBackWhole() {
    // One character less takes the other branch of `s.length() < MAX`, which nothing exercised.
    String large = TEN.repeat(DIRECT_TO_FILE / TEN.length()).substring(1);
    FileStringBuffer buffer = new FileStringBuffer(5);
    buffer.append(TEN);
    buffer.append(large);

    assertThat(buffer.toString()).isEqualTo(TEN + large);
    assertThat(written(buffer)).isEqualTo(TEN + large);
  }

  @Test(description = "The spill file is UTF-8, whatever the platform default charset is")
  public void aSpilledBufferKeepsCharactersTheDefaultCharsetCannotHold() throws Exception {
    // The temporary file used to be written and read through the platform default charset, so a
    // character that charset cannot encode was lost at spill time -- before the page writer, which
    // is explicitly UTF-8, ever saw it. A child JVM because the default charset is fixed at start.
    String out = runProbeUnder("windows-1252");

    assertThat(out).isEqualTo(SUPPLEMENTARY);
  }

  /** U+1F600 and a combining acute: neither survives windows-1252. */
  private static final String SUPPLEMENTARY = new String(Character.toChars(0x1F600)) + "\u00e9";

  private static String runProbeUnder(String encoding) throws Exception {
    List<String> command =
        Arrays.asList(
            System.getProperty("java.home") + File.separator + "bin" + File.separator + "java",
            "-Dfile.encoding=" + encoding,
            // Both spellings: stdout.encoding only exists from JDK 19, and before it System.out
            // follows file.encoding -- which this test sets to a charset that cannot hold what the
            // child prints back, so the assertion would fail on the way home rather than in the
            // spill file it is about.
            "-Dstdout.encoding=UTF-8",
            "-Dsun.stdout.encoding=UTF-8",
            "-cp",
            System.getProperty("java.class.path"),
            SpillProbe.class.getName());
    Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
    String output;
    try (BufferedReader reader =
        new BufferedReader(
            new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
      output = reader.lines().filter(line -> line.startsWith("SPILLED=")).findFirst().orElse("");
    }
    process.waitFor(2, TimeUnit.MINUTES);
    return output.replaceFirst("^SPILLED=", "");
  }

  /** Spills a buffer past its threshold and prints back the one part that has to survive. */
  public static final class SpillProbe {
    public static void main(String[] args) {
      FileStringBuffer buffer = new FileStringBuffer(5);
      buffer.append(SUPPLEMENTARY);
      buffer.append(TEN.repeat(DIRECT_TO_FILE / TEN.length()));
      String back = buffer.toString();
      System.out.println("SPILLED=" + back.substring(0, SUPPLEMENTARY.length()));
    }
  }

  @Test(
      description =
          "A spill that fails is raised when the content is asked for, not while appending")
  public void aFailedSpillIsRaisedOnTheWayOutRatherThanOnTheWayIn() throws Exception {
    // Appending happens deep inside building a document -- for the JUnit report, inside a listener
    // TestNG calls bare -- so raising there ends the run at whatever tag happened to overflow.
    // The buffer records the fault and refuses to hand anything over instead.
    FileStringBuffer buffer = spilledOnceWithATailHeldBack();
    File temporary = temporaryFileOf(buffer);
    try {
      buffer.append("CCCCCC");
      buffer.append("DDDDDD");
    } finally {
      assertThat(temporary.setWritable(true)).isTrue();
    }

    assertThat(buffer.getInMemorySize()).isEqualTo(-1);
    assertThatThrownBy(buffer::toString, "toString handed back a document with a hole in it")
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("could not be written out");
    assertThatThrownBy(
            () -> buffer.toWriter(new StringWriter()),
            "toWriter wrote out a document with a hole in it")
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("could not be written out");
  }

  @Test(
      description =
          "A spill that fails inside the reader's own flush is raised, not handed back short")
  public void aFaultInsideTheReadersOwnFlushIsRaisedRatherThanTruncating() throws Exception {
    // The guard used to run before the flush, so a fault landing in that flush -- the disk filling
    // between the last append and the report, a cleaner removing the file -- was recorded and the
    // read went on regardless, returning the file without the builder's tail. Only the second read
    // complained, by which time the report was written. Two buffers because the first read of
    // either records the fault, and the second reader would then be raising for the recorded one.
    FileStringBuffer forToString = spilledOnceWithATailHeldBack();
    File first = temporaryFileOf(forToString);
    FileStringBuffer forToWriter = spilledOnceWithATailHeldBack();
    File second = temporaryFileOf(forToWriter);
    try {
      // The two-argument form: a description attached after assertThatThrownBy is lost when the
      // call does not throw, which is the one moment these are written for.
      assertThatThrownBy(
              forToString::toString,
              "toString handed back the file without the tail the builder still held")
          .isInstanceOf(IllegalStateException.class)
          .hasMessageContaining("could not be written out");
      assertThatThrownBy(
              () -> forToWriter.toWriter(new StringWriter()),
              "toWriter wrote out the file without the tail the builder still held")
          .isInstanceOf(IllegalStateException.class)
          .hasMessageContaining("could not be written out");
    } finally {
      assertThat(first.setWritable(true)).isTrue();
      assertThat(second.setWritable(true)).isTrue();
    }
  }

  /**
   * Spilled exactly once, with the next append still in the builder and the spill file made
   * read-only -- so the very first fault is the one the reader's own flush runs into. The caller
   * makes the file writable again.
   */
  private static FileStringBuffer spilledOnceWithATailHeldBack() throws Exception {
    FileStringBuffer buffer = new FileStringBuffer(4);
    buffer.append("AAAAAA");
    buffer.append("BBBBBB");
    assertThat(temporaryFileOf(buffer).setReadOnly()).isTrue();
    return buffer;
  }

  @Test(description = "A string large enough to go to the file directly stops at a recorded fault")
  public void aLargeStringAppendedAfterAFailedSpillDoesNotReachTheDisk() throws Exception {
    // flushToFile stops writing once a spill has failed, on the grounds that a failed write may
    // have left part of the builder on disk. The direct-to-file branch of append went on writing,
    // so anything of that size kept reaching the disk after the fault -- and the two branches
    // disagreed about whether that was safe.
    FileStringBuffer buffer = spilledOnceWithATailHeldBack();
    File temporary = temporaryFileOf(buffer);
    long spilled = temporary.length();
    try {
      buffer.append("CCCCCC");
    } finally {
      assertThat(temporary.setWritable(true)).isTrue();
    }

    // Writable again, so the write below would succeed if it were attempted.
    buffer.append(TEN.repeat(DIRECT_TO_FILE / TEN.length()));

    assertThat(temporary.length())
        .as("the spill file grew after the fault was recorded")
        .isEqualTo(spilled);
  }

  @Test(description = "Appending to a buffer whose spill failed does not raise")
  public void appendingAfterAFailedSpillIsSilent() throws Exception {
    // The half of the contract the report depends on: every push and pop after the fault has to
    // return normally, or the listener building the document dies on one of them.
    FileStringBuffer buffer = spilledOnceWithATailHeldBack();
    File temporary = temporaryFileOf(buffer);
    try {
      for (int i = 0; i < 50; i++) {
        buffer.append("CCCCCC");
      }
    } finally {
      assertThat(temporary.setWritable(true)).isTrue();
    }
  }

  @Test(description = "A buffer whose file is gone says so instead of answering an empty document")
  public void aBufferThatCannotBeReadBackSaysSo() throws Exception {
    // toWriter logged and returned, so a spilled panel whose temporary file disappeared was
    // dropped from the report in silence -- where toString() had always raised.
    FileStringBuffer buffer = new FileStringBuffer(5);
    buffer.append(TEN.repeat(DIRECT_TO_FILE / TEN.length()));
    assertThat(temporaryFileOf(buffer).delete()).isTrue();

    assertThatThrownBy(() -> buffer.toWriter(new StringWriter()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("could not be written out");
  }

  /** The spill file, which no accessor exposes. */
  private static File temporaryFileOf(FileStringBuffer buffer) throws Exception {
    Field field = FileStringBuffer.class.getDeclaredField("m_file");
    field.setAccessible(true);
    return (File) Objects.requireNonNull(field.get(buffer), "the buffer has not spilled");
  }

  @Test(description = "The failure names what failed, on a buffer that has no temporary file")
  public void aBufferThatNeverSpilledBlamesTheDestination() {
    // One catch covers both branches of toWriter, and it used to say the temporary file could not
    // be read back -- on a buffer that has no temporary file, when it was the destination that
    // broke. A full disk while index.html is being written is the likelier of the two.
    FileStringBuffer buffer = new FileStringBuffer();
    buffer.append("short, so nothing ever spilled");

    assertThatThrownBy(() -> buffer.toWriter(new BrokenWriter()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageNotContaining("temporary file")
        .hasRootCauseMessage("the destination is broken");
  }

  /** A destination that fails the way a full disk does. */
  private static final class BrokenWriter extends Writer {
    @Override
    public void write(char[] characters, int offset, int length) throws IOException {
      throw new IOException("the destination is broken");
    }

    @Override
    public void flush() {}

    @Override
    public void close() {}
  }

  /**
   * A destination that keeps what each write gives it, and fails one write, and its close, when
   * asked to.
   */
  private static final class RecordingWriter extends Writer {
    /** The number of the write that fails, counted from 1, or 0 for none. */
    private final int failingWrite;

    /** Whether {@link #close()} throws, after it records that it was called. */
    private final boolean failingClose;

    private final List<Integer> writes = new ArrayList<>();
    private final StringBuilder received = new StringBuilder();
    private boolean closed;

    RecordingWriter(int failingWrite) {
      this(failingWrite, false);
    }

    RecordingWriter(int failingWrite, boolean failingClose) {
      this.failingWrite = failingWrite;
      this.failingClose = failingClose;
    }

    @Override
    public void write(char[] characters, int offset, int length) throws IOException {
      writes.add(length);
      if (writes.size() == failingWrite) {
        throw new IOException("write " + failingWrite + " fails");
      }
      received.append(characters, offset, length);
    }

    @Override
    public void flush() {}

    @Override
    public void close() throws IOException {
      closed = true;
      if (failingClose) {
        throw new IOException("close fails");
      }
    }
  }

  // The package this test now sits in is @NullMarked, and passing null is the point of the test.
  @SuppressWarnings("NullAway")
  @Test
  public void appendingNothingIsRejectedByName() {
    assertThatThrownBy(() -> new FileStringBuffer(5).append(null))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("should not be null");
  }

  private static String written(FileStringBuffer buffer) {
    StringWriter writer = new StringWriter();
    buffer.toWriter(writer);
    return writer.toString();
  }
}
