package org.testng.internal.annotations;

import org.testng.annotations.IParametersAnnotation;

/** The values of a {@code @Parameters} annotation. */
public class ParametersAnnotation extends BaseAnnotation implements IParametersAnnotation {

  private String[] m_value = {};

  @Override
  public String[] getValue() {
    return m_value;
  }

  /**
   * Sets the names of the parameters. For each name, in order, TestNG passes one argument: the
   * system property of that name, else the testng.xml parameter of that name, else the
   * {@code @Optional} value.
   *
   * <p>A testng.xml parameter can come from a {@code <suite>}, {@code <test>}, {@code <class>} or
   * {@code <include>} tag. A value in an inner tag replaces the value of the same name in an outer
   * tag. The tags that count depend on the method. For example, a before-suite method gets only the
   * parameters of the {@code <suite>} tag.
   *
   * @param value the names.
   */
  public void setValue(String[] value) {
    m_value = value;
  }
}
