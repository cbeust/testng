package org.testng.internal;

import java.util.HashMap;
import java.util.Map;
import org.testng.IMethodSelectorContext;

/**
 * The default {@link IMethodSelectorContext}.
 *
 * <p>It holds a map in which the method selectors can share data, and a flag that tells TestNG not
 * to ask the next method selectors. TestNG creates one context for each method that it checks.
 *
 * <p>Created on Jan 3, 2007
 *
 * @author <a href="mailto:cedric@beust.com">Cedric Beust</a>
 */
public class DefaultMethodSelectorContext implements IMethodSelectorContext {
  private final Map<Object, Object> m_userData = new HashMap<>();
  private boolean m_isStopped = false;

  @Override
  public Map<Object, Object> getUserData() {
    return m_userData;
  }

  @Override
  public boolean isStopped() {
    return m_isStopped;
  }

  @Override
  public void setStopped(boolean stopped) {
    m_isStopped = stopped;
  }
}
