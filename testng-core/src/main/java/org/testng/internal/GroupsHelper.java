package org.testng.internal;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Helps to work out the groups that a {@code <test>} includes or excludes. */
public final class GroupsHelper {

  private GroupsHelper() {
    // A class of static methods only. Nobody creates an instance.
  }

  /**
   * Returns the groups in {@code groups}, together with the groups that they stand for.
   *
   * <p>A {@code <define>} tag makes a group out of other groups, for example:
   *
   * <pre>{@code
   * <groups>
   *   <define name="dynamicGroup">
   *     <include name="regressionMethod"/>
   *   </define>
   * </groups>
   * }</pre>
   *
   * <p>For each such group in {@code groups}, the result also holds the groups that it includes. It
   * follows a group that includes other defined groups too.
   *
   * @param metaGroups the groups that the {@code <define>} tags make, each with the groups that it
   *     includes.
   * @param groups the groups that a {@code <test>} includes or excludes.
   * @return the group names, each mapped to itself.
   */
  public static Map<String, String> createGroups(
      Map<String, List<String>> metaGroups, List<String> groups) {
    // Start with the groups as given.
    Map<String, String> result =
        new HashSet<>(groups).stream().collect(Collectors.toMap(g -> g, g -> g));

    if (metaGroups.isEmpty()) {
      return result;
    }

    List<String> unfinishedGroups = new ArrayList<>();
    collectGroups(groups, unfinishedGroups, metaGroups, result);

    while (!unfinishedGroups.isEmpty()) {
      List<String> uGroups = new ArrayList<>(unfinishedGroups);
      unfinishedGroups = new ArrayList<>();
      collectGroups(uGroups, unfinishedGroups, metaGroups, result);
    }

    return result;
  }

  private static void collectGroups(
      List<String> groups,
      List<String> unfinishedGroups,
      Map<String, List<String>> metaGroups,
      Map<String, String> result) {
    for (String gn : groups) {
      List<String> subGroups = metaGroups.get(gn);
      if (subGroups == null) {
        continue;
      }
      for (String sg : subGroups) {
        if (null == result.get(sg)) {
          result.put(sg, sg);
          unfinishedGroups.add(sg);
        }
      }
    }
  }
}
