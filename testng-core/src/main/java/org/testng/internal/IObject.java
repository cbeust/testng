package org.testng.internal;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Holds the test instances of a class. A class has more than one instance when a {@code @Factory}
 * creates them.
 */
public interface IObject {

  /**
   * Returns the instances that TestNG calls the test methods on. Without a {@code @Factory}, this
   * is usually one instance.
   *
   * @param create {@code true} to throw a {@link org.testng.TestNGException} when TestNG finds no
   *     constructor that it can call. With {@code false}, the result is then empty. The flag
   *     applies only when TestNG calls the constructor itself, not for a {@code @Guice} class.
   * @param errorMsgPrefix the text that the error message gives as the root cause. It can be empty
   *     or {@code null}.
   * @return the instances.
   */
  IdentifiableObject[] getObjects(boolean create, @Nullable String errorMsgPrefix);

  /**
   * Returns the hash codes of the instances that {@link #addObject} added.
   *
   * <p>{@link ClassImpl} computes them in {@link #getObjects}, so the result is empty before the
   * first call of that method.
   *
   * @return the hash codes.
   */
  long[] getObjectHashCodes();

  /**
   * Adds a test instance.
   *
   * @param instance the instance to add.
   */
  void addObject(IdentifiableObject instance);

  /**
   * Returns the hash codes of the instances of {@code object}. See {@link #getObjectHashCodes()}.
   *
   * @param object the object to read.
   * @return the hash codes, or an empty array when {@code object} is not an {@link IObject}.
   */
  static long[] objectHashCodes(@Nullable Object object) {
    return cast(object).map(IObject::getObjectHashCodes).orElse(new long[] {});
  }

  /**
   * Returns the test instances of {@code object}, with an empty text for the error message.
   *
   * @param object the object to read.
   * @param create {@code true} to throw a {@link org.testng.TestNGException} when TestNG finds no
   *     constructor that it can call. With {@code false}, the result is then empty. The flag
   *     applies only when TestNG calls the constructor itself, not for a {@code @Guice} class.
   * @return the instances, or an empty array when {@code object} is not an {@link IObject}.
   */
  static IdentifiableObject[] objects(@Nullable Object object, boolean create) {
    return objects(object, create, "");
  }

  /**
   * Returns the test instances of {@code object}. See {@link #getObjects(boolean, String)}.
   *
   * @param object the object to read.
   * @param create {@code true} to throw a {@link org.testng.TestNGException} when TestNG finds no
   *     constructor that it can call. With {@code false}, the result is then empty. The flag
   *     applies only when TestNG calls the constructor itself, not for a {@code @Guice} class.
   * @param errorMsgPrefix the text that the error message gives as the root cause. It can be empty
   *     or {@code null}.
   * @return the instances, or an empty array when {@code object} is not an {@link IObject}.
   */
  static IdentifiableObject[] objects(
      @Nullable Object object, boolean create, @Nullable String errorMsgPrefix) {
    return cast(object)
        .map(it -> it.getObjects(create, errorMsgPrefix))
        .orElse(new IdentifiableObject[] {});
  }

  /**
   * Returns {@code object} as an {@link IObject}.
   *
   * @param object the object to cast.
   * @return the object, or an empty {@link Optional} when it is not an {@link IObject}.
   */
  static Optional<IObject> cast(@Nullable Object object) {
    if (object instanceof IObject) {
      return Optional.of((IObject) object);
    }
    return Optional.empty();
  }

  /**
   * A test instance, together with a unique id. Two of these objects are equal when their ids are
   * equal.
   */
  final class IdentifiableObject {
    private final Object instance;
    private final UUID instanceId;

    /**
     * Wraps {@code instance}, with a new random id.
     *
     * @param instance the test instance.
     */
    public IdentifiableObject(Object instance) {
      this(instance, UUID.randomUUID());
    }

    /**
     * Wraps {@code instance}, with the id {@code instanceId}.
     *
     * @param instance the test instance.
     * @param instanceId the id.
     */
    public IdentifiableObject(Object instance, UUID instanceId) {
      this.instance = instance;
      this.instanceId = instanceId;
    }

    /**
     * Returns the test instance in {@code object}.
     *
     * @param object the wrapper, or {@code null}.
     * @return the instance, or {@code null} when {@code object} is {@code null}.
     */
    public static @Nullable Object unwrap(@Nullable IdentifiableObject object) {
      if (object == null) {
        return null;
      }
      return object.getInstance();
    }

    /**
     * Returns the id that tells this test instance apart from the others. {@code equals} and {@code
     * hashCode} use only this id, and not the test instance.
     *
     * @return the id.
     */
    public UUID getInstanceId() {
      return instanceId;
    }

    /**
     * Returns the test instance that this object wraps.
     *
     * @return the instance.
     */
    public Object getInstance() {
      return instance;
    }

    @Override
    public boolean equals(Object object) {
      if (this == object) {
        return true;
      }
      if (object == null || getClass() != object.getClass()) {
        return false;
      }
      IdentifiableObject that = (IdentifiableObject) object;
      return Objects.equals(instanceId, that.instanceId);
    }

    @Override
    public int hashCode() {
      return Objects.hash(instanceId);
    }
  }
}
