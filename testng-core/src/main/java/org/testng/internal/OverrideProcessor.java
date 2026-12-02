package org.testng.internal;

import java.util.Arrays;
import java.util.Collection;
import org.jspecify.annotations.Nullable;
import org.testng.xml.IPostProcessor;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;

/**
 * Replaces the groups of each {@code <test>} with the groups that {@link org.testng.TestNG} sets,
 * for example from the {@code -groups} and {@code -excludegroups} options. An empty list of groups
 * changes nothing.
 */
public class OverrideProcessor implements IPostProcessor {

  private final String @Nullable [] m_groups;
  private final String @Nullable [] m_excludedGroups;

  /**
   * Creates the processor.
   *
   * @param groups the groups to include, or {@code null}.
   * @param excludedGroups the groups to exclude, or {@code null}.
   */
  public OverrideProcessor(String @Nullable [] groups, String @Nullable [] excludedGroups) {
    m_groups = groups;
    m_excludedGroups = excludedGroups;
  }

  @Override
  public Collection<XmlSuite> process(Collection<XmlSuite> suites) {
    for (XmlSuite s : suites) {
      if (m_groups != null && m_groups.length > 0) {
        for (XmlTest t : s.getTests()) {
          t.setIncludedGroups(Arrays.asList(m_groups));
        }
      }

      if (m_excludedGroups != null && m_excludedGroups.length > 0) {
        for (XmlTest t : s.getTests()) {
          t.setExcludedGroups(Arrays.asList(m_excludedGroups));
        }
      }
    }

    return suites;
  }
}
