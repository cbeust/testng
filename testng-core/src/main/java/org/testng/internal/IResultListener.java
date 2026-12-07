package org.testng.internal;

import org.testng.IConfigurationListener;
import org.testng.ITestListener;

/**
 * A listener for the results of both the test methods and the configuration methods. It joins
 * {@link ITestListener} and {@link IConfigurationListener} in one interface.
 *
 * @author <a href='mailto:the_mindstorm@evolva.ro'>Alexandru Popescu</a>
 */
public interface IResultListener extends ITestListener, IConfigurationListener {}
