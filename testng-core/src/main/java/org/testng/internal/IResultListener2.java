package org.testng.internal;

import org.testng.IConfigurationListener;

/**
 * The same as {@link IResultListener}. It adds no methods. Listeners such as {@link
 * org.testng.TestListenerAdapter} implement it.
 */
public interface IResultListener2 extends IResultListener, IConfigurationListener {}
