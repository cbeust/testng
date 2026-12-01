package org.testng.internal;

import java.io.IOException;
import java.io.InputStream;

/**
 * Loads the class of a dynamic data provider in a class loader of its own.
 *
 * <p>A test names such a class with {@code @Test(dataProviderDynamicClass = "...")}. A loader of
 * its own makes it possible for the Java virtual machine (JVM) to unload the class later. The JVM
 * can do that once neither TestNG nor other code holds the class. See {@link
 * DataProviderMethodRemovable}. A class that the normal class loader loads stays in memory for the
 * whole run.
 */
public class DataProviderLoader extends ClassLoader {
  /**
   * Returns the class with the name {@code path}. When this loader does not have the class yet, it
   * loads it.
   *
   * <p>This loader reads the bytes of the class file as a resource, through the class loader that
   * loaded TestNG.
   *
   * @param path the full name of the class, for example {@code com.example.Data}.
   * @return the class.
   * @throws ClassNotFoundException when the class file cannot be found or read.
   */
  public Class loadClazz(String path) throws ClassNotFoundException {
    Class clazz = findLoadedClass(path);
    if (clazz == null) {
      byte[] bt = loadClassData(path);
      clazz = defineClass(path, bt, 0, bt.length);
    }

    return clazz;
  }

  private byte[] loadClassData(String className) throws ClassNotFoundException {
    InputStream in =
        this.getClass()
            .getClassLoader()
            .getResourceAsStream(className.replace(".", "/") + ".class");
    if (in == null) {
      throw new ClassNotFoundException("Cannot load resource input stream: " + className);
    }

    byte[] classBytes;
    try {
      classBytes = in.readAllBytes();
    } catch (IOException e) {
      throw new ClassNotFoundException("ERROR reading class file" + e);
    }

    if (classBytes == null) {
      throw new ClassNotFoundException("Cannot load class: " + className);
    }

    return classBytes;
  }
}
