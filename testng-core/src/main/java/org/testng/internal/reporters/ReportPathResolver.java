package org.testng.internal.reporters;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.testng.TestNGException;

/**
 * Maps report names to path components without changing the names shown in reports.
 *
 * <p>The configured output root may resolve through symbolic links. TestNG rejects symbolic links,
 * junctions, and other special entries as derived report directories. A concurrent filesystem
 * change can still redirect a later write.
 *
 * <p>Equal names share a path. Case variants can also share a path on case-insensitive filesystems.
 */
public final class ReportPathResolver {
  private static final String ENCODED_PREFIX = "__testng_";
  private static final int MAX_PLAIN_BYTES = 180;
  private static final char[] HEX = "0123456789abcdef".toCharArray();

  private ReportPathResolver() {}

  /** Reports a filesystem failure while inspecting a report directory. */
  public static final class InspectionException extends TestNGException {
    private InspectionException(String message, IOException cause) {
      super(message, cause);
    }
  }

  /** Returns a stable path component for a logical suite or test name, including a null name. */
  public static String component(@Nullable String logicalName) {
    String name = String.valueOf(logicalName);
    if (isPlainComponent(name)) {
      return name;
    }
    try {
      MessageDigest hasher = MessageDigest.getInstance("SHA-256");
      for (int i = 0; i < name.length(); i++) {
        char character = name.charAt(i);
        hasher.update((byte) (character >>> 8));
        hasher.update((byte) character);
      }
      byte[] digest = hasher.digest();
      char[] encoded = new char[ENCODED_PREFIX.length() + digest.length * 2];
      ENCODED_PREFIX.getChars(0, ENCODED_PREFIX.length(), encoded, 0);
      for (int i = 0; i < digest.length; i++) {
        encoded[ENCODED_PREFIX.length() + i * 2] = HEX[(digest[i] >>> 4) & 0x0f];
        encoded[ENCODED_PREFIX.length() + i * 2 + 1] = HEX[digest[i] & 0x0f];
      }
      return new String(encoded);
    } catch (NoSuchAlgorithmException impossible) {
      throw new AssertionError("SHA-256 is unavailable", impossible);
    }
  }

  /**
   * Resolves a logical directory name under a configured output directory.
   *
   * <p>This method validates the physical target but preserves the configured path spelling in the
   * returned path. A relative output directory therefore stays relative.
   */
  public static Path directory(@Nullable String outputDirectory, String logicalName) {
    String rootName = Objects.requireNonNull(outputDirectory, "report output directory");
    Path root = canonicalRoot(rootName);
    Path target = root.resolve(component(logicalName));
    if (!target.startsWith(root)) {
      throw new TestNGException("Report path escapes its output directory");
    }
    validateDirectory(target);
    return path(rootName, logicalName);
  }

  /** Maps a logical name to a report directory without accessing the filesystem. */
  public static Path path(@Nullable String outputDirectory, String logicalName) {
    return Paths.get(Objects.requireNonNull(outputDirectory, "report output directory"))
        .resolve(component(logicalName));
  }

  /** Rejects a derived report directory that is a link, special file, or non-directory file. */
  public static void validateDirectory(String directory) {
    validateDirectory(Paths.get(directory));
  }

  private static void validateDirectory(Path directory) {
    try {
      BasicFileAttributes attributes =
          Files.readAttributes(directory, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
      if (attributes.isSymbolicLink()) {
        throw new TestNGException("Report directory is a symbolic link: " + directory);
      }
      // Windows junctions may be reported as both directories and other file types.
      if (attributes.isOther() || !attributes.isDirectory()) {
        throw new TestNGException("Report directory is not a directory: " + directory);
      }
    } catch (NoSuchFileException missing) {
      // The report writer creates missing directories.
    } catch (IOException e) {
      throw new InspectionException("Cannot inspect report directory: " + directory, e);
    }
  }

  private static Path canonicalRoot(String outputDirectory) {
    // Let the filesystem resolve links and parent segments before appending missing components.
    Path root = Paths.get(outputDirectory).toAbsolutePath();
    Path existing = root;
    Deque<Path> missing = new ArrayDeque<>();
    while (!Files.exists(existing, LinkOption.NOFOLLOW_LINKS)) {
      Path parent = existing.getParent();
      if (parent == null) {
        throw new TestNGException("Cannot resolve report output root: " + root);
      }
      missing.addFirst(Objects.requireNonNull(existing.getFileName()));
      existing = parent;
    }
    try {
      Path canonical = existing.toRealPath();
      if (!Files.isDirectory(canonical)) {
        throw new TestNGException("Report output root is not a directory: " + canonical);
      }
      for (Path part : missing) {
        canonical = canonical.resolve(part);
      }
      return canonical;
    } catch (IOException e) {
      throw new TestNGException("Cannot resolve report output root: " + root, e);
    }
  }

  private static boolean isPlainComponent(String name) {
    if (name.isEmpty()
        || name.equals(".")
        || name.equals("..")
        || name.regionMatches(true, 0, ENCODED_PREFIX, 0, ENCODED_PREFIX.length())
        || name.endsWith(" ")
        || name.endsWith(".")
        || name.getBytes(StandardCharsets.UTF_8).length > MAX_PLAIN_BYTES
        || !Normalizer.isNormalized(name, Normalizer.Form.NFC)) {
      return false;
    }
    String base = name.split("\\.", 2)[0].toUpperCase(Locale.ROOT);
    if (base.equals("CON")
        || base.equals("PRN")
        || base.equals("AUX")
        || base.equals("NUL")
        || base.matches("COM[1-9]")
        || base.matches("LPT[1-9]")) {
      return false;
    }
    for (int offset = 0; offset < name.length(); ) {
      int codePoint = name.codePointAt(offset);
      if (!(Character.isLetterOrDigit(codePoint)
          || codePoint == ' '
          || codePoint == '-'
          || codePoint == '_'
          || codePoint == '.'
          || codePoint == '('
          || codePoint == ')'
          || codePoint == '+'
          || codePoint == '@')) {
        return false;
      }
      offset += Character.charCount(codePoint);
    }
    return true;
  }
}
