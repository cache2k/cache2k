// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.core.eviction.AbstractEviction;
import org.cache2k.AnyCache;
import org.cache2k.Cache;
import org.cache2k.Cache2kBuilder;
import org.cache2k.ForwardingCache;
import org.cache2k.LongCache;
import org.cache2k.config.CacheBuildContext;
import org.cache2k.config.CacheWrapper;
import org.cache2k.core.api.InternalCache;
import org.cache2k.event.CacheEntryCreatedListener;
import org.cache2k.event.CacheEntryExpiredListener;
import org.cache2k.io.CacheWriter;
import org.cache2k.test.util.TestingBase;
import org.cache2k.testing.category.FastTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.cache2k.expiry.ExpiryTimeValues.NOW;

/**
 * The {@code long} operations of {@link LongCache} for a heap cache, a wired cache and a
 * cache wrapper that does not implement the interface.
 */
@Category(FastTests.class)
@RunWith(Parameterized.class)
public class LongCacheTest extends TestingBase {

  static final long K1 = (1L << 40) + 1;
  static final long K2 = -(1L << 33);
  static final long K3 = 3;
  /** Edge cases: sign, range limits, keys with the same low bits or the same hash code */
  static final long[] EDGE_KEYS = {0, -1, 1, Long.MIN_VALUE, Long.MAX_VALUE,
    Integer.MIN_VALUE, Integer.MAX_VALUE, 1L << 32, (1L << 32) + 1, 7, 7 + (1L << 32), -7 - (1L << 32)};

  enum Variant { HEAP, WIRED, WRAPPED }

  @Parameterized.Parameters(name = "{0}")
  public static Iterable<Object[]> variants() {
    return Arrays.asList(new Object[][]{{Variant.HEAP}, {Variant.WIRED}, {Variant.WRAPPED}});
  }

  private final Variant variant;

  public LongCacheTest(Variant variant) {
    this.variant = variant;
  }

  private Cache2kBuilder<Long, Integer> newBuilder() {
    Cache2kBuilder<Long, Integer> b = builder(Long.class, Integer.class);
    switch (variant) {
      case WIRED:
        b.addListener((CacheEntryCreatedListener<Long, Integer>) (cache, entry) -> { });
        break;
      case WRAPPED:
        b.setup(b2 -> b2.config().setCacheWrapper(new CacheWrapper() {
          @Override
          public <K, V> Cache<K, V> wrap(CacheBuildContext<K, V> context, Cache<K, V> cache) {
            return new ForwardingCache<K, V>() {
              @Override
              protected Cache<K, V> delegate() {
                return cache;
              }
            };
          }
        }));
        break;
      default:
    }
    return b;
  }

  private LongCache<Integer> build(Cache2kBuilder<Long, Integer> b) {
    LongCache<Integer> c = b.buildForLongKey();
    if (variant == Variant.WRAPPED) {
      assertThat(c).isNotInstanceOf(InternalCache.class);
    }
    return c;
  }

  /** The same cache as {@link Cache}, for the operations with a key object */
  @SuppressWarnings("unchecked")
  private static Cache<Long, Integer> generic(LongCache<Integer> c) {
    return c.requestInterface(Cache.class);
  }

  /**
   * The interface {@link LongCache} is no {@link Cache}, the implementation is both, and both
   * views reach the same entries.
   */
  @Test
  public void conversionBetweenInterfaces() {
    LongCache<Integer> c = build(newBuilder());
    assertThat(Cache.class.isAssignableFrom(LongCache.class))
      .as("no overloads with a key object, so no ambiguous calls")
      .isFalse();
    assertThat(c).isInstanceOf(AnyCache.class);
    assertThat(c.requestInterface(InternalCache.class))
      .as("an interface of the cache, not of a forwarder")
      .isNotNull();
    Cache<Long, Integer> g = generic(c);
    assertThat(g).isNotNull();
    c.put(K1, 1);
    assertThat(g.peek(K1)).isEqualTo(1);
    g.put(K2, 2);
    assertThat(c.peek(K2)).isEqualTo(2);
    assertThat(g.requestInterface(LongCache.class).peek(K1)).isEqualTo(1);
  }

  @Test
  public void buildReturnsSpecializedInterface() {
    Cache<Long, Integer> c = newBuilder().build();
    if (variant == Variant.WRAPPED) {
      assertThat(c).isNotInstanceOf(LongCache.class);
    } else {
      assertThat(c).isInstanceOf(LongCache.class);
    }
    assertThat(c.requestInterface(LongCache.class)).isNotNull();
  }

  @Test
  public void wrongKeyType() {
    assertThatThrownBy(() -> Cache2kBuilder.of(Integer.class, Integer.class).buildForLongKey())
      .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> Cache2kBuilder.forUnknownTypes().buildForLongKey())
      .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  public void operations() {
    LongCache<Integer> c = build(newBuilder());
    assertThat(c.get(K1)).isNull();
    assertThat(c.peek(K1)).isNull();
    assertThat(c.getEntry(K1)).isNull();
    assertThat(c.peekEntry(K1)).isNull();
    assertThat(c.containsKey(K1)).isFalse();
    c.put(K1, 1);
    assertThat(c.get(K1)).isEqualTo(1);
    assertThat(generic(c).get(K1)).isEqualTo(1);
    assertThat(c.peek(K1)).isEqualTo(1);
    assertThat(c.containsKey(K1)).isTrue();
    assertThat(c.getEntry(K1).getKey()).isEqualTo((Long) K1);
    assertThat(c.getEntry(K1).getValue()).isEqualTo(1);
    assertThat(c.peekEntry(K1).getKey()).isEqualTo((Long) K1);
    assertThat(c.putIfAbsent(K1, 2)).isFalse();
    assertThat(c.putIfAbsent(K2, 2)).isTrue();
    assertThat(generic(c).peek(K2)).isEqualTo(2);
    assertThat(c.peekAndPut(K1, 3)).isEqualTo(1);
    assertThat(c.peekAndReplace(K1, 4)).isEqualTo(3);
    assertThat(c.peekAndReplace(K3, 4)).isNull();
    assertThat(c.containsKey(K3)).isFalse();
    assertThat(c.replace(K1, 5)).isTrue();
    assertThat(c.replace(K3, 5)).isFalse();
    assertThat(c.replaceIfEquals(K1, 5, 6)).isTrue();
    assertThat(c.replaceIfEquals(K1, 5, 7)).isFalse();
    assertThat(c.peekAndRemove(K1)).isEqualTo(6);
    assertThat(c.peekAndRemove(K1)).isNull();
    assertThat(c.containsAndRemove(K2)).isTrue();
    assertThat(c.containsAndRemove(K2)).isFalse();
    c.put(K1, 1);
    assertThat(c.removeIfEquals(K1, 2)).isFalse();
    assertThat(c.removeIfEquals(K1, 1)).isTrue();
    c.put(K1, 1);
    c.remove(K1);
    assertThat(c.containsKey(K1)).isFalse();
    AtomicInteger calls = new AtomicInteger();
    assertThat(c.computeIfAbsent(K1, k -> {
      assertThat(k).isEqualTo(K1);
      calls.incrementAndGet();
      return 9;
    })).isEqualTo(9);
    assertThat(c.computeIfAbsent(K1, k -> 10)).isEqualTo(9);
    assertThat(calls.get()).isEqualTo(1);
    assertThat(c.<Long>invoke(K1, entry -> entry.getKey())).isEqualTo((Long) K1);
    c.mutate(K1, entry -> entry.setValue(11));
    assertThat(c.get(K1)).isEqualTo(11);
    assertThat(c.keys()).containsExactly((Long) K1);
    c.expireAt(K1, NOW);
    assertThat(c.containsKey(K1)).isFalse();
  }

  @Test
  public void edgeKeys() {
    LongCache<Integer> c = build(newBuilder());
    for (int i = 0; i < EDGE_KEYS.length; i++) {
      c.put(EDGE_KEYS[i], i);
    }
    Set<Long> expectedKeys = new HashSet<>();
    for (int i = 0; i < EDGE_KEYS.length; i++) {
      assertThat(c.get(EDGE_KEYS[i])).isEqualTo(i);
      assertThat(generic(c).peek(EDGE_KEYS[i])).isEqualTo(i);
      expectedKeys.add(EDGE_KEYS[i]);
    }
    assertThat(c.keys()).containsExactlyInAnyOrderElementsOf(expectedKeys);
    for (int i = 0; i < EDGE_KEYS.length; i += 2) {
      c.remove(EDGE_KEYS[i]);
    }
    for (int i = 0; i < EDGE_KEYS.length; i++) {
      assertThat(c.containsKey(EDGE_KEYS[i])).isEqualTo(i % 2 == 1);
    }
  }

  @Test
  public void loader() {
    List<Long> loadedKeys = new CopyOnWriteArrayList<>();
    LongCache<Integer> c = build(newBuilder()
      .loader(key -> {
        loadedKeys.add(key);
        return (int) (key % 1000);
      }));
    assertThat(c.get(K1)).isEqualTo((int) (K1 % 1000));
    assertThat(c.getEntry(K2).getKey()).isEqualTo((Long) K2);
    assertThat(loadedKeys).containsExactly((Long) K1, (Long) K2);
    assertThat(c.get(K1)).isEqualTo((int) (K1 % 1000));
    assertThat(loadedKeys).hasSize(2);
  }

  @Test
  public void eviction() {
    final int size = 1000;
    LongCache<Integer> c = build(newBuilder().entryCapacity(size));
    for (int i = 0; i < size * 5; i++) {
      c.put(K1 + (1L << 32) * i, i);
    }
    assertThat(c.asMap().size())
      .isBetween(size - AbstractEviction.MAXIMAL_CHUNK_SIZE, size);
    for (Long key : c.keys()) {
      int i = (int) ((key - K1) / (1L << 32));
      assertThat(c.peek(key.longValue())).isEqualTo(i);
    }
  }

  @Test
  public void writerAndListenersGetBoxedKey() {
    List<Long> written = new CopyOnWriteArrayList<>();
    List<Long> created = new CopyOnWriteArrayList<>();
    LongCache<Integer> c = build(newBuilder()
      .writer(new CacheWriter<Long, Integer>() {
        @Override
        public void write(Long key, Integer value) {
          written.add(key);
        }

        @Override
        public void delete(Long key) { }
      })
      .addListener((CacheEntryCreatedListener<Long, Integer>) (cache, entry) ->
        created.add(entry.getKey())));
    c.put(K1, 1);
    c.put(K3, 3);
    assertThat(written).containsExactly((Long) K1, (Long) K3);
    assertThat(created).containsExactly((Long) K1, (Long) K3);
  }

  @Test
  public void expiryTimerEvent() {
    enableFastClock();
    List<Long> expired = new CopyOnWriteArrayList<>();
    LongCache<Integer> c = build(newBuilder()
      .expireAfterWrite(100, TimeUnit.MILLISECONDS)
      .addListener((CacheEntryExpiredListener<Long, Integer>) (cache, entry) ->
        expired.add(entry.getKey())));
    c.put(K1, 1);
    sleep(200);
    await("expired", () -> expired.contains((Long) K1));
    assertThat(c.containsKey(K1)).isFalse();
  }

}
