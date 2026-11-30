package org.testng.reporters;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.jspecify.annotations.Nullable;
import org.testng.log4testng.Logger;

/**
 * A string buffer that flushes its content to a temporary file whenever the internal string buffer
 * becomes larger than MAX. If the buffer never reaches that size, no file is ever created and
 * everything happens in memory, so the overhead compared to StringBuffer/StringBuilder is minimal.
 *
 * <p>Note: calling toString() will force the entire string to be loaded in memory, use toWriter()
 * if you need to avoid this.
 *
 * <p>This class is not multi thread safe.
 *
 * @since Nov 9, 2012
 */
public class FileStringBuffer implements IBuffer {
  static final int MAX = 100000;

  /**
   * The number of characters that {@link #toWriter(Writer)} copies from the in-memory builder into
   * each write to the destination.
   *
   * <p>The value is the default buffer size of {@link BufferedWriter} in OpenJDK, which {@code
   * toWriter} used to pass the whole content through. On such a JDK the destination therefore gets
   * writes of the same sizes as before. The Java API does not specify that buffer size, so another
   * JDK may have split the content differently; nothing depends on the sizes matching.
   * Package-private so the tests can put a surrogate pair on this boundary.
   */
  static final int WRITE_CHUNK = 8192;

  private static final boolean VERBOSE = RuntimeBehavior.verboseMode();
  private static final Logger LOGGER = Logger.getLogger(FileStringBuffer.class);

  private @Nullable File m_file;
  private StringBuilder m_sb = new StringBuilder();
  private final int m_maxCharacters;

  /**
   * What went wrong while spilling, if anything did.
   *
   * <p>Recorded rather than raised on the spot. Appending happens deep inside building a document
   * -- for the JUnit report, inside a listener, which TestNG calls with nothing around it -- so
   * raising there ends the run at an arbitrary tag. Raising when the buffer is asked for its
   * content instead puts the failure where the report is produced, and names the report rather than
   * the tag that happened to overflow.
   */
  private @Nullable IOException spillFailure;

  public FileStringBuffer() {
    this(MAX);
  }

  public FileStringBuffer(int maxCharacters) {
    m_maxCharacters = maxCharacters;
  }

  @Override
  public FileStringBuffer append(CharSequence s) {
    if (s == null) {
      throw new IllegalArgumentException(
          "CharSequence (Argument 0 of FileStringBuffer#append) should not be null");
    }
    //    m_sb.append(s);
    if (m_sb.length() > m_maxCharacters) {
      flushToFile();
    }
    if (s.length() < MAX) {
      // Small string, add it to our internal buffer
      m_sb.append(s);
    } else {
      // Big string, add it to the temporary file directly
      flushToFile();
      spill(s);
    }
    return this;
  }

  @Override
  public int getInMemorySize() {
    // Keep subclasses on their existing path: they can change the behavior of either reader.
    return getClass() == FileStringBuffer.class && m_file == null && spillFailure == null
        ? m_sb.length()
        : -1;
  }

  /**
   * Writes the content of this buffer to {@code fw}.
   *
   * <p>What happens to {@code fw} depends on where the content is:
   *
   * <ul>
   *   <li>A buffer that never spilled writes its content to {@code fw} 8192 characters at a time,
   *       then closes {@code fw}. It also closes {@code fw} after a failed write. If closing fails
   *       too, that failure is added to the write failure as a suppressed exception.
   *   <li>A buffer that spilled copies its temporary file to {@code fw} through a {@link
   *       BufferedWriter}, and flushes {@code fw} once the copy succeeds. It leaves {@code fw} open
   *       whether the copy succeeds or fails, so the caller closes it.
   * </ul>
   *
   * <p>A buffer that failed to spill earlier throws before it writes anything, and leaves {@code
   * fw} open.
   *
   * @throws IllegalArgumentException if {@code fw} is null
   * @throws IllegalStateException if the content cannot be read or written, with the {@link
   *     IOException} as its cause, or if the buffer failed to spill earlier
   */
  @Override
  public void toWriter(Writer fw) {
    if (fw == null) {
      throw new IllegalArgumentException(
          "Writer (Argument 0 of FileStringBuffer#toWriter) should not be null");
    }
    settleBeforeReading();
    try {
      if (m_file == null) {
        // This path closes the destination when it ends, also after a failed write. The spilled
        // path below only flushes it.
        try (Writer destination = fw) {
          copy(m_sb, destination);
        }
      } else {
        BufferedWriter bw = new BufferedWriter(fw);
        try (FileReader reader = new FileReader(m_file, StandardCharsets.UTF_8)) {
          copy(reader, bw);
        }
        bw.flush();
      }
    } catch (IOException e) {
      // Not logged and swallowed: the caller would receive a document silently missing everything
      // this buffer held, which is what toString() has always refused to do. The wording covers
      // both branches above -- a buffer that never spilled has no temporary file, and the fault
      // there is the destination, which is the likelier one while index.html is being written.
      throw new IllegalStateException("A buffer could not be written out", e);
    }
  }

  /**
   * Writes the content of {@code input} to {@code output}, {@link #WRITE_CHUNK} characters at a
   * time.
   *
   * <p>Each chunk goes through the same array. {@code input.toString()} would copy all of the
   * content at once, and a buffer with a large {@code maxCharacters} holds a lot of content before
   * it spills.
   */
  private static void copy(StringBuilder input, Writer output) throws IOException {
    int length = input.length();
    char[] chunk = new char[Math.min(length, WRITE_CHUNK)];
    int start = 0;
    while (start < length) {
      // Counted from what is left, not as `start + WRITE_CHUNK`: that sum overflows on the last
      // chunk of a builder longer than 2,147,475,456 characters.
      int count = Math.min(WRITE_CHUNK, length - start);
      input.getChars(start, start + count, chunk, 0);
      output.write(chunk, 0, count);
      start += count;
    }
  }

  private static void copy(Reader input, Writer output) throws IOException {
    char[] buf = new char[MAX];
    while (true) {
      int length = input.read(buf);
      if (length < 0) {
        break;
      }
      output.write(buf, 0, length);
    }
  }

  private void flushToFile() {
    if (m_sb.length() == 0) {
      return;
    }
    spill(m_sb);
    // Unconditionally: once a spill has failed nothing will read this buffer out, so what it still
    // holds is discarded rather than grown without bound.
    m_sb = new StringBuilder();
  }

  /**
   * The one way onto the temporary file, for the builder and for a string too large to go through
   * it. Nothing more goes to a file that is already damaged: retrying is not safe, since a failed
   * write may have left part of what it was given on disk, and writing it again would duplicate it.
   */
  private void spill(CharSequence content) {
    if (spillFailure != null) {
      return;
    }
    try {
      File file = temporaryFile();
      p("Size " + content.length() + ", flushing to " + file);
      try (FileWriter fw = new FileWriter(file, StandardCharsets.UTF_8, true /* append */)) {
        fw.append(content);
      }
    } catch (IOException e) {
      recordSpillFailure(e);
    }
  }

  /**
   * What both readers do first: the flush, then the guard, in that order. The fault that lands
   * inside this very flush -- the disk filling between the last append and the report, a cleaner
   * removing the file -- is recorded by it, and a guard that ran before it would let the read go on
   * and hand back the file without the builder's tail.
   */
  private void settleBeforeReading() {
    if (m_file != null) {
      flushToFile();
    }
    requireNothingWentWrongSpilling();
  }

  /** Keeps the first fault: the ones after it are consequences of a buffer already damaged. */
  private void recordSpillFailure(IOException e) {
    if (spillFailure == null) {
      spillFailure = e;
    }
  }

  /** Raises here, where the content is asked for, rather than where the spill went wrong. */
  private void requireNothingWentWrongSpilling() {
    if (spillFailure != null) {
      throw new IllegalStateException("A buffer could not be written out", spillFailure);
    }
  }

  /**
   * Creates the temporary file on first use.
   *
   * <p>Not left to {@link #flushToFile()}: that one answers early when the in-memory builder is
   * empty, which it is when the very first thing appended is a string larger than MAX -- and it
   * then went straight on to write to the file it had just decided not to create.
   *
   * @return the file this buffer spills to
   * @throws IOException if it cannot be created, which the caller records rather than raises
   */
  private File temporaryFile() throws IOException {
    if (m_file == null) {
      m_file = File.createTempFile("testng", "fileStringBuffer");
      m_file.deleteOnExit();
      p("Created temp file " + m_file);
    }
    return m_file;
  }

  private static void p(String s) {
    if (VERBOSE) {
      LOGGER.info("[FileStringBuffer] " + s);
    }
  }

  @Override
  public String toString() {
    settleBeforeReading();
    if (m_file == null) {
      return m_sb.toString();
    }
    try {
      return new String(Files.readAllBytes(m_file.toPath()), StandardCharsets.UTF_8);
    } catch (IOException e) {
      // Named rather than logged and answered as null: every caller dereferences the result
      // immediately, so the alternative is a NullPointerException one frame further away.
      throw new IllegalStateException("The temporary file of a buffer could not be read back", e);
    }
  }
}
