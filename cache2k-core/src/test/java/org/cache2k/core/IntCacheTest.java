// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.core.eviction.AbstractEviction;
import org.cache2k.AnyCache;
import org.cache2k.Cache;
import org.cache2k.Cache2kBuilder;
import org.cache2k.ForwardingCache;
import org.cache2k.IntCache;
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
 * The {@code int} operations of {@link IntCache} for a heap cache, a wired cache and a
 * cache wrapper that does not implement the interface.
 */
@Category(FastTests.class)
@RunWith(Parameterized.class)
public class IntCacheTest extends TestingBase {

  static final int K1 = 1;
  static final int K2 = 2;
  static final int K3 = -3;
  /** Edge cases: sign, range limits, keys with the same low bits or the same hash code */
  static final int[] EDGE_KEYS =
    {0, -1, 1, Integer.MIN_VALUE, Integer.MAX_VALUE, 1 << 16, (1 << 16) + 1};

  enum Variant { HEAP, WIRED, WRAPPED }

  @Parameterized.Parameters(name = "{0}")
  public static Iterable<Object[]> variants() {
    return Arrays.asList(new Object[][]{{Variant.HEAP}, {Variant.WIRED}, {Variant.WRAPPED}});
  }

  private final Variant variant;

  public IntCacheTest(Variant variant) {
    this.variant = variant;
  }

  private Cache2kBuilder<Integer, Integer> newBuilder() {
    Cache2kBuilder<Integer, Integer> b = builder(Integer.class, Integer.class);
    switch (variant) {
      case WIRED:
        b.addListener((CacheEntryCreatedListener<Integer, Integer>) (cache, entry) -> { });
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

  private IntCache<Integer> build(Cache2kBuilder<Integer, Integer> b) {
    IntCache<Integer> c = b.buildForIntKey();
    if (variant == Variant.WRAPPED) {
      assertThat(c).isNotInstanceOf(InternalCache.class);
    }
    return c;
  }

  /** The same cache as {@link Cache}, for the operations with a key object */
  @SuppressWarnings("unchecked")
  private static Cache<Integer, Integer> generic(IntCache<Integer> c) {
    return c.requestInterface(Cache.class);
  }

  /**
   * The interface {@link IntCache} is no {@link Cache}, the implementation is both, and both
   * views reach the same entries.
   */
  @Test
  public void conversionBetweenInterfaces() {
    IntCache<Integer> c = build(newBuilder());
    assertThat(Cache.class.isAssignableFrom(IntCache.class))
      .as("no overloads with a key object, so no ambiguous calls")
      .isFalse();
    assertThat(c).isInstanceOf(AnyCache.class);
    assertThat(c.requestInterface(InternalCache.class))
      .as("an interface of the cache, not of a forwarder")
      .isNotNull();
    Cache<Integer, Integer> g = generic(c);
    assertThat(g).isNotNull();
    c.put(K1, 1);
    assertThat(g.peek(K1)).isEqualTo(1);
    g.put(K2, 2);
    assertThat(c.peek(K2)).isEqualTo(2);
    assertThat(g.requestInterface(IntCache.class).peek(K1)).isEqualTo(1);
  }

  @Test
  public void buildReturnsSpecializedInterface() {
    Cache<Integer, Integer> c = newBuilder().build();
    if (variant == Variant.WRAPPED) {
      assertThat(c).isNotInstanceOf(IntCache.class);
    } else {
      assertThat(c).isInstanceOf(IntCache.class);
    }
    assertThat(c.requestInterface(IntCache.class)).isNotNull();
  }

  @Test
  public void wrongKeyType() {
    assertThatThrownBy(() -> Cache2kBuilder.of(Long.class, Integer.class).buildForIntKey())
      .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> Cache2kBuilder.forUnknownTypes().buildForIntKey())
      .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  public void operations() {
    IntCache<Integer> c = build(newBuilder());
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
    assertThat(c.getEntry(K1).getKey()).isEqualTo((Integer) K1);
    assertThat(c.getEntry(K1).getValue()).isEqualTo(1);
    assertThat(c.peekEntry(K1).getKey()).isEqualTo((Integer) K1);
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
    assertThat(c.<Integer>invoke(K1, entry -> entry.getKey())).isEqualTo((Integer) K1);
    c.mutate(K1, entry -> entry.setValue(11));
    assertThat(c.get(K1)).isEqualTo(11);
    assertThat(c.keys()).containsExactly((Integer) K1);
    c.expireAt(K1, NOW);
    assertThat(c.containsKey(K1)).isFalse();
  }

  @Test
  public void edgeKeys() {
    IntCache<Integer> c = build(newBuilder());
    for (int i = 0; i < EDGE_KEYS.length; i++) {
      c.put(EDGE_KEYS[i], i);
    }
    Set<Integer> expectedKeys = new HashSet<>();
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
    List<Integer> loadedKeys = new CopyOnWriteArrayList<>();
    IntCache<Integer> c = build(newBuilder()
      .loader(key -> {
        loadedKeys.add(key);
        return (int) (key % 1000);
      }));
    assertThat(c.get(K1)).isEqualTo((int) (K1 % 1000));
    assertThat(c.getEntry(K2).getKey()).isEqualTo((Integer) K2);
    assertThat(loadedKeys).containsExactly((Integer) K1, (Integer) K2);
    assertThat(c.get(K1)).isEqualTo((int) (K1 % 1000));
    assertThat(loadedKeys).hasSize(2);
  }

  @Test
  public void eviction() {
    final int size = 1000;
    IntCache<Integer> c = build(newBuilder().entryCapacity(size));
    for (int i = 0; i < size * 5; i++) {
      c.put(K1 + 7 * i, i);
    }
    assertThat(c.asMap().size())
      .isBetween(size - AbstractEviction.MAXIMAL_CHUNK_SIZE, size);
    for (Integer key : c.keys()) {
      int i = (int) ((key - K1) / 7);
      assertThat(c.peek(key.intValue())).isEqualTo(i);
    }
  }

  @Test
  public void writerAndListenersGetBoxedKey() {
    List<Integer> written = new CopyOnWriteArrayList<>();
    List<Integer> created = new CopyOnWriteArrayList<>();
    IntCache<Integer> c = build(newBuilder()
      .writer(new CacheWriter<Integer, Integer>() {
        @Override
        public void write(Integer key, Integer value) {
          written.add(key);
        }

        @Override
        public void delete(Integer key) { }
      })
      .addListener((CacheEntryCreatedListener<Integer, Integer>) (cache, entry) ->
        created.add(entry.getKey())));
    c.put(K1, 1);
    c.put(K3, 3);
    assertThat(written).containsExactly((Integer) K1, (Integer) K3);
    assertThat(created).containsExactly((Integer) K1, (Integer) K3);
  }

  @Test
  public void expiryTimerEvent() {
    enableFastClock();
    List<Integer> expired = new CopyOnWriteArrayList<>();
    IntCache<Integer> c = build(newBuilder()
      .expireAfterWrite(100, TimeUnit.MILLISECONDS)
      .addListener((CacheEntryExpiredListener<Integer, Integer>) (cache, entry) ->
        expired.add(entry.getKey())));
    c.put(K1, 1);
    sleep(200);
    await("expired", () -> expired.contains((Integer) K1));
    assertThat(c.containsKey(K1)).isFalse();
  }

}
