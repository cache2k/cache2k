// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.extra.config.test;

import org.cache2k.extra.config.generic.ConfigurationException;
import org.cache2k.extra.config.generic.ConfigurationParser;
import org.cache2k.extra.config.generic.ConfigurationTokenizer;
import org.cache2k.extra.config.generic.ParsedConfiguration;
import org.cache2k.extra.config.generic.StandardVariableExpander;
import org.cache2k.extra.config.generic.StaxConfigTokenizer;
import org.cache2k.extra.config.generic.VariableExpander;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static java.lang.System.getenv;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.cache2k.extra.config.generic.ConfigurationTokenizer.Property;

/**
 * @author Jens Wilke
 */
public class ParseCompleteTest {

  ParsedConfiguration parse() throws Exception {
    InputStream is = this.getClass().getResourceAsStream("/config.xml");
    ConfigurationTokenizer pp = new StaxConfigTokenizer("/config.xml", is, null);
    return ConfigurationParser.parse(pp);
  }

  @Test
  public void parseIt() throws Exception {
    ParsedConfiguration topLevel = parse();
    assertThat(topLevel.getPropertyMap().get("version").getValue()).isEqualTo("1.0");
    ParsedConfiguration defaults = topLevel.getSection("defaults");
    assertThat(defaults).isNotNull();
    assertThat(defaults.getSection("cache").getPropertyMap().get("suppressExceptions").getValue()).isEqualTo("true");
    ParsedConfiguration caches = topLevel.getSection("caches");
    assertThat(caches).isNotNull();
    assertThat(caches.getSection("products").getPropertyMap().get("entryCapacity").getValue()).isEqualTo("5");
    assertThat(caches.getSection("products").getSection("eviction"))
      .as("cache has eviction section")
      .isNotNull();
    assertThat(caches.getSection("products").getSection("eviction")
      .getPropertyMap().get("aValue").getValue()).isEqualTo("123");
    assertThat(topLevel.getStringPropertyByPath("caches.products.eviction.aValue")).isEqualTo("123");
    assertThat(topLevel.getStringPropertyByPath("NOEXISTENT.PROPERTY")).isNull();
  }

  @Test
  public void parseAndExpand() throws Exception {
    InputStream is = this.getClass().getResourceAsStream("/config.xml");
    ConfigurationTokenizer pp = new StaxConfigTokenizer("/config.xml", is, null);
    ParsedConfiguration cfg = ConfigurationParser.parse(pp);
    VariableExpander expander = new StandardVariableExpander();
    expander.expand(cfg);
    String homeDirectory = getenv("HOME");
    assertThat(cfg.getStringPropertyByPath("properties.homeDirectory")).isEqualTo(homeDirectory);
    assertThat(cfg.getStringPropertyByPath("properties.forward")).isEqualTo("123");
    assertThat(cfg.getStringPropertyByPath("caches.hallo.entryCapacity")).isEqualTo("5");
    assertThat(cfg.getStringPropertyByPath("caches.products.eviction.duplicateName")).isEqualTo("products");
    assertThat(cfg.getStringPropertyByPath("caches.products.eviction.bValue")).isEqualTo("123");
    assertThat(cfg.getStringPropertyByPath("caches.products.eviction.cValue")).isEqualTo("123");
    assertThat(cfg.getStringPropertyByPath("caches.products.eviction.dValue")).isEqualTo("[123]");
    assertThat(cfg.getStringPropertyByPath("caches.products.eviction.eValue")).isEqualTo("123-products");
    assertThat(cfg.getStringPropertyByPath("caches.products.eviction.directory")).isEqualTo(homeDirectory);
    assertThat(cfg.getStringPropertyByPath("properties.illegalScope")).isEqualTo("${CHACKA.farusimatasa}");
    assertThat(cfg.getStringPropertyByPath("properties.noClose")).isEqualTo("${ENV.HOME");
  }

  @Test
  public void cyclicReferenceProtection() throws Exception {
    assertThatCode(() -> {
      String fileName = "/cyclic-variable.xml";
      InputStream is = this.getClass().getResourceAsStream(fileName);
      ConfigurationTokenizer pp = new StaxConfigTokenizer(fileName, is, null);
      ParsedConfiguration cfg = ConfigurationParser.parse(pp);
      VariableExpander expander = new StandardVariableExpander();
      expander.expand(cfg);
    }).isInstanceOf(ConfigurationException.class);
  }

  /**
   * The tokens and the parsed configuration print their content, used in error messages and
   * for debugging.
   */
  @Test
  public void tokensToString() throws Exception {
    ConfigurationTokenizer pp = tokenizer(
      "<cache2k><version>1.0</version><caches><cache><name>c</name></cache></caches></cache2k>");
    List<String> tokens = new ArrayList<>();
    ConfigurationTokenizer.Item item;
    while ((item = pp.next()) != null) {
      tokens.add(item.toString());
    }
    assertThat(tokens).contains(
      "Nest{sectionName='cache2k'}",
      "Property{name='version', value='1.0'}",
      "Unnest");
    ParsedConfiguration cfg = ConfigurationParser.parse(tokenizer(
      "<cache2k><caches><cache><name>c</name></cache></caches></cache2k>"));
    ParsedConfiguration cache = cfg.getSection("caches").getSection("c");
    cache.setType("type");
    assertThat(cache.toString()).isEqualTo("ParsedSection{container=caches, name=c, type=type");
  }

  /**
   * A property after a section, in a container of sections.
   */
  @Test
  public void sectionStartExpected() {
    assertThatCode(() -> ConfigurationParser.parse(tokenizer(
      "<cache2k><caches><cache><name>c</name></cache><bla>x</bla></caches></cache2k>")))
      .isInstanceOf(ConfigurationException.class)
      .hasMessageContaining("section start expected");
  }

  private static ConfigurationTokenizer tokenizer(String xml) throws Exception {
    return new StaxConfigTokenizer("test",
      new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)), null);
  }

  @Test
  public void parseViaStax() throws Exception {
    InputStream is = this.getClass().getResourceAsStream("/config.xml");
    ConfigurationTokenizer pp = new StaxConfigTokenizer("/config.xml", is, null);
    ParsedConfiguration cfg = ConfigurationParser.parse(pp);
    is = this.getClass().getResourceAsStream("/config.xml");
    pp = new StaxConfigTokenizer("/config.xml", is, null);
    ParsedConfiguration cfg2 = ConfigurationParser.parse(pp);
    compare(cfg, cfg2);
  }

  /** Recursively compare the parsed configuration objects */
  void compare(ParsedConfiguration c1, ParsedConfiguration c2) {
    assertThat(c2.getName())
      .as("name")
      .isEqualTo(c1.getName());
    assertThat(c2.getPropertyContext())
      .as("context")
      .isEqualTo(c1.getPropertyContext());
    assertThat(extractSortedKeys(c2.getPropertyMap()))
      .as("property keys")
      .isEqualTo(extractSortedKeys(c1.getPropertyMap()));
    for (Property p : c1.getPropertyMap().values()) {
      Property p2 = c2.getPropertyMap().get(p.getName());
      assertThat(p2.getSource()).isEqualTo(p.getSource());
      assertThat(p2.getLineNumber()).isEqualTo(p.getLineNumber());
      assertThat(p2.getName()).isEqualTo(p.getName());
      assertThat(p2.getValue()).isEqualTo(p.getValue());
    }
    assertThat(extractNames(c2.getSections()))
      .as("section names")
      .isEqualTo(extractNames(c1.getSections()));
    assertThat(c2.getSections().size())
      .as("section count")
      .isEqualTo(c1.getSections().size());
    for (int i = 0; i < c1.getSections().size(); i++) {
      compare(c1.getSections().get(i), c2.getSections().get(i));
    }
  }

  List<String> extractSortedKeys(Map<String, ?> m) {
    List<String> l = new ArrayList<String>();
    l.addAll(m.keySet());
    Collections.sort(l);
    return l;
  }

  List<String> extractNames(Collection<ParsedConfiguration> lc) {
    List<String> l = new ArrayList<String>();
    for (ParsedConfiguration c : lc)
    if (c.getName() != null) {
      l.add(c.getName());
    }
    return l;
  }

}
