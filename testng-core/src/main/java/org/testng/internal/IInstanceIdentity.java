package org.testng.internal;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * An object, usually a test method, that can name the test instance that it belongs to.
 *
 * <p>TestNG uses the id of the instance to group methods by instance.
 */
public interface IInstanceIdentity {

  /**
   * The value that {@link #getInstanceId(Object)} returns for a method that has no instance.
   *
   * <p>Callers use the result as a map key, to group methods by instance. A {@code null} key would
   * make each map accept {@code null}, and each caller decide what it means. This one shared value
   * keeps the key present. All the methods without an instance go into the same group.
   */
  Object NO_INSTANCE =
      new Object() {
        @Override
        public String toString() {
          return "NO_INSTANCE";
        }
      };

  /**
   * Returns the unique id of the test instance of this object.
   *
   * @return the id, or {@code null} when this object has no instance.
   */
  @Nullable
  UUID getInstanceId();

  /**
   * Tells if {@code object} has an instance, that is, if {@link #getInstanceId(Object)} returns
   * something other than {@link #NO_INSTANCE}.
   *
   * <p>An object that is not an {@link IInstanceIdentity} always has an instance.
   *
   * @param object the object to check.
   * @return {@code true} when the object has an instance.
   */
  // Compare with ==, not with equals(). For an object that is not an IInstanceIdentity,
  // getInstanceId returns the object itself, and TestNG does not own its equals(). That user code
  // could say that the object equals NO_INSTANCE.
  @SuppressWarnings("ReferenceEquality")
  static boolean carriesInstance(Object object) {
    return getInstanceId(object) != NO_INSTANCE;
  }

  /**
   * Returns the id of the test instance of {@code object}, to group methods by instance.
   *
   * @param object the object to read the id from.
   * @return for an {@link IInstanceIdentity}, the id of its instance, or {@link #NO_INSTANCE} when
   *     it has none. For any other object, the object itself.
   */
  static Object getInstanceId(Object object) {
    if (object instanceof IInstanceIdentity) {
      UUID instanceId = ((IInstanceIdentity) object).getInstanceId();
      return instanceId == null ? NO_INSTANCE : instanceId;
    }
    return object;
  }
}
