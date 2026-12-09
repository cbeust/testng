package org.testng.internal;

/** Gives the version of TestNG that runs, and prints the start-up banner. */
public final class Version {

  /**
   * The {@code Implementation-Version} from the manifest of the TestNG jar. It is {@code
   * "[WORKING]"} when the classes have no manifest with that entry, for example when they run from
   * a build folder.
   */
  public static final String VERSION = initVersion();

  private static String initVersion() {
    final String version = Version.class.getPackage().getImplementationVersion();
    return version != null ? version : "[WORKING]";
  }

  /**
   * Returns {@link #VERSION}.
   *
   * @return the version of TestNG, or {@code "[WORKING]"} when it is not known.
   */
  public static String getVersionString() {
    return VERSION;
  }

  /** Prints a banner with the version of TestNG and its author to standard output. */
  public static void displayBanner() {
    System.out.println(
        "...\n... TestNG " + getVersionString() + " by Cédric Beust (cedric@beust.com)\n...\n");
  }
}
