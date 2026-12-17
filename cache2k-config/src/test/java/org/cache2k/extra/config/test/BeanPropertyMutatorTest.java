// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.extra.config.test;

import org.cache2k.extra.config.generic.BeanPropertyMutator;
import org.cache2k.extra.config.generic.ConfigurationException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * @see BeanPropertyMutator
 */
public class BeanPropertyMutatorTest {

  @Test
  public void namesAndMutate() throws Exception {
    BeanPropertyMutator m = new BeanPropertyMutator(Bean.class);
    assertThat(m.getNames()).containsExactly("value");
    assertThat(m.getType("value")).isEqualTo(int.class);
    Bean bean = new Bean();
    m.mutate(bean, "value", 47);
    assertThat(bean.value).isEqualTo(47);
    assertThatCode(() -> m.mutate(bean, "other", 1))
      .isInstanceOf(ConfigurationException.class)
      .hasMessageContaining("Missing mutator for other");
  }

  @Test
  public void ambiguousSetter() {
    assertThatCode(() -> new BeanPropertyMutator(AmbiguousBean.class))
      .isInstanceOf(IllegalArgumentException.class)
      .hasMessageContaining("Ambiguous setter for property 'value'");
  }

  public static class Bean {
    int value;
    public void setValue(int v) { value = v; }
  }

  public static class AmbiguousBean {
    public void setValue(int v) { }
    public void setValue(String v) { }
  }

}
