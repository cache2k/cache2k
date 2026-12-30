// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.Cache;
import org.cache2k.api.event.CacheEntryCreatedListener;
import org.cache2k.api.event.CacheEventListenerException;
import org.cache2k.api.expiry.ExpiryTimeValues;
import org.cache2k.api.io.AsyncBulkCacheLoader;
import org.cache2k.api.io.AsyncCacheLoader;
import org.cache2k.api.io.BulkCacheLoader;
import org.cache2k.api.io.CacheLoaderException;
import org.cache2k.test.util.TestingBase;
import org.cache2k.testing.category.FastTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.IntConsumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * Exceptions in a bulk load of {@code getAll}, see {@link BulkAction} and
 * {@link BulkResultCollector}.
 */
@Category(FastTests.class)
public class BulkExceptionTest extends TestingBase {

  /**
   * The listener throws for every key, more than one exception: a
   * {@link BulkOperationException} with one exception as cause.
   */
  @Test
  public void listenerExceptionForAllKeys() {
    Cache<Integer, Integer> c = bulkCacheWithListener(key -> {
      throw new IllegalStateException("listener");
    });
    assertThatCode(() -> c.getAll(Arrays.asList(1, 2, 3)))
      .isInstanceOf(BulkOperationException.class)
      .hasMessageContaining("3 out of 3");
  }

  /**
   * One exception is propagated alone.
   */
  @Test
  public void listenerExceptionForOneKey() {
    Cache<Integer, Integer> c = bulkCacheWithListener(key -> {
      if (key == 2) {
        throw new IllegalStateException("listener");
      }
    });
    assertThatCode(() -> c.getAll(Arrays.asList(1, 2, 3)))
      .isNotInstanceOf(BulkOperationException.class)
      .hasRootCauseInstanceOf(IllegalStateException.class);
  }

  /**
   * An error from the listener is wrapped, like any listener exception.
   */
  @Test
  public void listenerError() {
    Cache<Integer, Integer> c = bulkCacheWithListener(key -> {
      if (key == 2) {
        throw new MyError();
      }
    });
    assertThatCode(() -> c.getAll(Arrays.asList(1, 2, 3)))
      .isInstanceOf(CacheEventListenerException.class)
      .hasCauseInstanceOf(MyError.class);
  }

  static class MyError extends Error { }

  /**
   * The expiry policy fails for every key, the exception is handled like a loader exception.
   * {@code getAll} throws if no value is available.
   */
  @Test
  public void expiryPolicyExceptionForAllKeys() {
    Cache<Integer, Integer> c = builder()
      .bulkLoader(identityBulkLoader())
      .expiryPolicy((key, value, startTime, currentEntry) -> {
        throw new IllegalStateException("expiry");
      })
      .build();
    assertThatCode(() -> c.getAll(Arrays.asList(1, 2, 3)))
      .isInstanceOf(CacheLoaderException.class)
      .hasMessageContaining("3 out of 3");
  }

  /**
   * The expiry policy fails for one key, the map contains the other keys.
   */
  @Test
  public void expiryPolicyExceptionForOneKey() {
    Cache<Integer, Integer> c = builder()
      .bulkLoader(identityBulkLoader())
      .expiryPolicy((key, value, startTime, currentEntry) -> {
        if (key == 2) {
          throw new IllegalStateException("expiry");
        }
        return ExpiryTimeValues.ETERNAL;
      })
      .build();
    Map<Integer, Integer> map = c.getAll(Arrays.asList(1, 2, 3));
    assertThat(map).containsEntry(1, 1).containsEntry(3, 3);
    assertThatCode(() -> map.get(2)).isInstanceOf(CacheLoaderException.class);
  }

  /**
   * The loader fails for all keys, {@code getAll} throws a {@link CacheLoaderException}.
   */
  @Test
  public void loaderExceptionForAllKeys() {
    Cache<Integer, Integer> c = builder()
      .bulkLoader((BulkCacheLoader<Integer, Integer>) keys -> {
        throw new IllegalStateException("load");
      })
      .build();
    assertThatCode(() -> c.getAll(Arrays.asList(1, 2)))
      .isInstanceOf(CacheLoaderException.class);
  }

  /**
   * Async loader, the listener throws for every key: same exception as with the
   * synchronous bulk load.
   */
  @Test
  public void asyncListenerExceptionForAllKeys() {
    Cache<Integer, Integer> c = asyncCacheWithListener(key -> {
      throw new IllegalStateException("listener");
    });
    assertThatCode(() -> c.getAll(Arrays.asList(1, 2, 3)))
      .isInstanceOf(BulkOperationException.class)
      .hasMessageContaining("3 out of 3");
  }

  /**
   * Async loader, one listener exception is propagated alone, as with the synchronous
   * bulk load.
   */
  @Test
  public void asyncListenerExceptionForOneKey() {
    Cache<Integer, Integer> c = asyncCacheWithListener(key -> {
      if (key == 2) {
        throw new IllegalStateException("listener");
      }
    });
    assertThatCode(() -> c.getAll(Arrays.asList(1, 2, 3)))
      .isInstanceOf(CacheEventListenerException.class)
      .hasRootCauseInstanceOf(IllegalStateException.class);
  }

  /**
   * Async loader fails for one key, the map contains the other keys.
   */
  @Test
  public void asyncLoaderExceptionForOneKey() {
    Cache<Integer, Integer> c = builder()
      .loader((AsyncCacheLoader<Integer, Integer>) (key, context, callback) -> {
        if (key == 2) {
          callback.onLoadFailure(new IllegalStateException("load"));
        } else {
          callback.onLoadSuccess(key);
        }
      })
      .build();
    Map<Integer, Integer> map = c.getAll(Arrays.asList(1, 2, 3));
    assertThat(map).containsEntry(1, 1).containsEntry(3, 3);
    assertThatCode(() -> map.get(2)).isInstanceOf(CacheLoaderException.class);
  }

  private Cache<Integer, Integer> asyncCacheWithListener(IntConsumer listener) {
    return builder()
      .loader((AsyncCacheLoader<Integer, Integer>) (key, context, callback) ->
        callback.onLoadSuccess(key))
      .addListener((CacheEntryCreatedListener<Integer, Integer>) (cache, entry) ->
        listener.accept(entry.getKey()))
      .build();
  }

  private static BulkCacheLoader<Integer, Integer> identityBulkLoader() {
    return keys -> {
      Map<Integer, Integer> map = new HashMap<>();
      keys.forEach(key -> map.put(key, key));
      return map;
    };
  }

  private Cache<Integer, Integer> bulkCacheWithListener(IntConsumer listener) {
    return builder()
      .bulkLoader(identityBulkLoader())
      .addListener((CacheEntryCreatedListener<Integer, Integer>) (cache, entry) ->
        listener.accept(entry.getKey()))
      .build();
  }

  /**
   * A bulk loader that completes a key that was not requested gets an exception, the
   * requested keys are loaded normally.
   */
  @Test
  public void bulkCallbackForKeyNotRequested() {
    AtomicReference<Throwable> callbackException = new AtomicReference<>();
    Cache<Integer, Integer> c = builder()
      .bulkLoader((AsyncBulkCacheLoader<Integer, Integer>) (keys, context, callback) -> {
        try {
          callback.onLoadSuccess(4711, 4711);
        } catch (Throwable t) {
          callbackException.set(t);
        }
        for (Integer key : keys) {
          callback.onLoadSuccess(key, key);
        }
      })
      .build();
    assertThat(c.getAll(Arrays.asList(1, 2))).containsEntry(1, 1).containsEntry(2, 2);
    assertThat(callbackException.get())
      .isInstanceOf(IllegalStateException.class)
      .hasMessageContaining("not part of request");
    assertThat(c.containsKey(4711)).isFalse();
  }

  /**
   * An eternal cache without resilience policy does not suppress a load exception, even
   * if a value is present.
   */
  @Test
  public void eternalNoSuppression() {
    AtomicBoolean fail = new AtomicBoolean();
    Cache<Integer, Integer> c = builder()
      .eternal(true)
      .loader(key -> {
        if (fail.get()) {
          throw new IllegalStateException("load");
        }
        return key;
      })
      .build();
    assertThat(c.get(1)).isEqualTo(1);
    fail.set(true);
    assertThatCode(() -> c.reloadAll(Arrays.asList(1)).get())
      .hasRootCauseInstanceOf(IllegalStateException.class);
    assertThat(c.containsKey(1)).as("exception expires immediately").isFalse();
  }

}
