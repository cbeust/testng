package org.testng.internal;

import org.jspecify.annotations.Nullable;
import org.testng.ITestContext;
import org.testng.ITestNGListener;
import org.testng.ITestNGListenerFactory;
import org.testng.ITestObjectFactory;
import org.testng.internal.objects.Dispenser;
import org.testng.internal.objects.pojo.BasicAttributes;
import org.testng.internal.objects.pojo.CreationAttributes;

/**
 * Creates listeners when no other {@link ITestNGListenerFactory} is set.
 *
 * <p>TestNG uses this factory when no {@code @Listeners} annotation names a listener factory, and
 * the configuration has none either.
 */
public final class DefaultListenerFactory implements ITestNGListenerFactory {

  private final ITestObjectFactory m_objectFactory;
  private final ITestContext context;

  /**
   * Creates a listener factory.
   *
   * @param objectFactory the factory that creates the listener objects.
   * @param context the context of the {@code <test>}.
   */
  public DefaultListenerFactory(ITestObjectFactory objectFactory, ITestContext context) {
    this.m_objectFactory = objectFactory;
    this.context = context;
  }

  @Override
  public @Nullable ITestNGListener createListener(Class<? extends ITestNGListener> listenerClass) {
    BasicAttributes ba = new BasicAttributes(null, listenerClass);
    CreationAttributes attributes = new CreationAttributes(context, ba, null);
    return (ITestNGListener) Dispenser.newInstance(this.m_objectFactory).dispense(attributes);
  }
}
