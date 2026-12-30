// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.Cache;
import org.cache2k.api.Cache2kBuilder;
import org.cache2k.api.event.CacheEntryCreatedListener;
import org.cache2k.api.event.CacheEntryRemovedListener;
import org.cache2k.api.event.CacheEntryUpdatedListener;
import org.cache2k.api.expiry.RefreshAheadPolicy;
import org.cache2k.api.io.AsyncCacheLoader;
import org.cache2k.api.io.CacheLoader;
import org.cache2k.api.io.CacheLoaderException;
import org.cache2k.api.io.CacheWriter;
import org.cache2k.api.io.CacheWriterException;
import org.cache2k.test.util.TestingBase;
import org.cache2k.testing.SimulatedClock;
import org.cache2k.testing.category.FastTests;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.cache2k.pinpoint.Await.awaitLatch;
import static org.cache2k.pinpoint.Await.waitFor;
import static org.cache2k.pinpoint.PinpointParameters.TIMEOUT_SECONDS;

/**
 * A put or remove does not wait for a running load of the same key but neutralises it:
 * the write is done at once, the loaded value is not stored. The operation that started
 * the load returns the current value, or its loaded value if the entry has no data.
 * Tested with the heap cache and the wired cache, which is used when listeners are present.
 */
@Category(FastTests.class)
public class BlindWriteDuringLoadTest extends TestingBase {

  private static final int KEY = 1;
  private static final int LOADED = 10;
  private static final int PUT = 20;

  /** Loader that blocks in its first call until released */
  static class BlockingLoader implements CacheLoader<Integer, Integer> {
    final CountDownLatch started = new CountDownLatch(1);
    final CountDownLatch release = new CountDownLatch(1);
    final AtomicInteger calls = new AtomicInteger();

    @Override
    public Integer load(Integer key) throws Exception {
      if (calls.incrementAndGet() == 1) {
        started.countDown();
        awaitLatch(release);
      }
      return LOADED;
    }
  }

  private final BlockingLoader loader = new BlockingLoader();
  private final List<String> events = Collections.synchronizedList(new ArrayList<>());

  private Cache2kBuilder<Integer, Integer> withListeners(Cache2kBuilder<Integer, Integer> b) {
    return b
      .addListener((CacheEntryCreatedListener<Integer, Integer>) (c, e) ->
        events.add("created " + e.getValue()))
      .addListener((CacheEntryUpdatedListener<Integer, Integer>) (c, e, n) ->
        events.add("updated " + n.getValue()))
      .addListener((CacheEntryRemovedListener<Integer, Integer>) (c, e) ->
        events.add("removed " + e.getValue()));
  }

  private Cache<Integer, Integer> cache(boolean wired) {
    Cache2kBuilder<Integer, Integer> b = builder().loader(loader);
    if (wired) {
      withListeners(b);
    }
    return b.build();
  }

  private static <T> CompletableFuture<T> inThread(Callable<T> callable) {
    CompletableFuture<T> f = new CompletableFuture<>();
    new Thread(() -> {
      try {
        f.complete(callable.call());
      } catch (Throwable t) {
        f.completeExceptionally(t);
      }
    }, "BlindWriteDuringLoadTest").start();
    return f;
  }

  private static <T> T result(CompletableFuture<T> f) throws Exception {
    return f.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
  }

  /** Run the write in another thread and wait for it, while the loader is blocked */
  private static void writeDoesNotWait(Runnable write) throws Exception {
    result(inThread(() -> {
      write.run();
      return null;
    }));
  }

  @Test
  public void putDuringLoad() throws Exception {
    putDuringLoad(false);
  }

  @Test
  public void putDuringLoadWired() throws Exception {
    putDuringLoad(true);
  }

  private void putDuringLoad(boolean wired) throws Exception {
    Cache<Integer, Integer> c = cache(wired);
    CompletableFuture<Integer> get = inThread(() -> c.get(KEY));
    awaitLatch(loader.started);
    writeDoesNotWait(() -> c.put(KEY, PUT));
    assertThat(c.peek(KEY)).isEqualTo(PUT);
    assertThat(get).isNotDone();
    loader.release.countDown();
    assertThat(result(get)).as("get returns the put value").isEqualTo(PUT);
    assertThat(c.peek(KEY)).isEqualTo(PUT);
    assertThat(loader.calls.get()).isEqualTo(1);
    if (wired) {
      assertThat(events).containsExactly("created " + PUT);
    }
  }

  @Test
  public void removeDuringLoad() throws Exception {
    removeDuringLoad(false);
  }

  @Test
  public void removeDuringLoadWired() throws Exception {
    removeDuringLoad(true);
  }

  private void removeDuringLoad(boolean wired) throws Exception {
    Cache<Integer, Integer> c = cache(wired);
    CompletableFuture<Integer> get = inThread(() -> c.get(KEY));
    awaitLatch(loader.started);
    writeDoesNotWait(() -> c.remove(KEY));
    loader.release.countDown();
    assertThat(result(get)).as("get returns its loaded value").isEqualTo(LOADED);
    assertThat(c.containsKey(KEY)).as("loaded value not stored").isFalse();
    assertThat(loader.calls.get()).isEqualTo(1);
    if (wired) {
      assertThat(events).isEmpty();
    }
  }

  @Test
  public void containsAndRemoveDuringLoad() throws Exception {
    containsAndRemoveDuringLoad(false);
  }

  @Test
  public void containsAndRemoveDuringLoadWired() throws Exception {
    containsAndRemoveDuringLoad(true);
  }

  private void containsAndRemoveDuringLoad(boolean wired) throws Exception {
    Cache<Integer, Integer> c = cache(wired);
    CompletableFuture<Integer> get = inThread(() -> c.get(KEY));
    awaitLatch(loader.started);
    assertThat(result(inThread(() -> c.containsAndRemove(KEY)))).isFalse();
    loader.release.countDown();
    assertThat(result(get)).isEqualTo(LOADED);
    assertThat(c.containsKey(KEY)).isFalse();
  }

  @Test
  public void putAllAndRemoveAllDuringLoad() throws Exception {
    putAllAndRemoveAllDuringLoad(false);
  }

  @Test
  public void putAllAndRemoveAllDuringLoadWired() throws Exception {
    putAllAndRemoveAllDuringLoad(true);
  }

  private void putAllAndRemoveAllDuringLoad(boolean wired) throws Exception {
    Cache<Integer, Integer> c = cache(wired);
    CompletableFuture<Integer> get = inThread(() -> c.get(KEY));
    awaitLatch(loader.started);
    writeDoesNotWait(() -> c.putAll(Collections.singletonMap(KEY, PUT)));
    assertThat(c.peek(KEY)).isEqualTo(PUT);
    writeDoesNotWait(() -> c.removeAll(Collections.singleton(KEY)));
    writeDoesNotWait(() -> c.putAll(Collections.singletonMap(KEY, PUT + 1)));
    loader.release.countDown();
    assertThat(result(get))
      .as("load ran on the removed entry, the get returns its loaded value")
      .isEqualTo(LOADED);
    assertThat(c.peek(KEY)).isEqualTo(PUT + 1);
  }

  @Test
  public void getEntryAndGetAllDuringPut() throws Exception {
    getEntryAndGetAllDuringPut(false);
  }

  @Test
  public void getEntryAndGetAllDuringPutWired() throws Exception {
    getEntryAndGetAllDuringPut(true);
  }

  /**
   * The heap cache returns the result of the load for getEntry and getAll.
   */
  private void getEntryAndGetAllDuringPut(boolean wired) throws Exception {
    Cache<Integer, Integer> c = cache(wired);
    CompletableFuture<Integer> getEntry = inThread(() -> c.getEntry(KEY).getValue());
    awaitLatch(loader.started);
    writeDoesNotWait(() -> c.remove(KEY));
    loader.release.countDown();
    assertThat(result(getEntry)).isEqualTo(LOADED);
    assertThat(c.containsKey(KEY)).isFalse();
    assertThat(c.getAll(Collections.singleton(KEY)).get(KEY)).isEqualTo(LOADED);
    assertThat(c.containsKey(KEY)).isTrue();
  }

  @Test
  public void reloadAllDuringPut() throws Exception {
    reloadAllDuringPut(false);
  }

  @Test
  public void reloadAllDuringPutWired() throws Exception {
    reloadAllDuringPut(true);
  }

  /**
   * The wired cache loads in bulk mode, a put waits for that load. In any case the
   * put value stays.
   */
  private void reloadAllDuringPut(boolean wired) throws Exception {
    Cache<Integer, Integer> c = cache(wired);
    CompletableFuture<Void> reload = c.reloadAll(Collections.singleton(KEY));
    awaitLatch(loader.started);
    CompletableFuture<Void> put = inThread(() -> {
      c.put(KEY, PUT);
      return null;
    });
    if (!wired) {
      result(put);
    }
    loader.release.countDown();
    result(reload);
    result(put);
    assertThat(c.peek(KEY)).isEqualTo(PUT);
  }

  @Test
  public void conditionalWritesWait() throws Exception {
    conditionalWritesWait(false);
  }

  @Test
  public void conditionalWritesWaitWired() throws Exception {
    conditionalWritesWait(true);
  }

  private void conditionalWritesWait(boolean wired) throws Exception {
    Cache<Integer, Integer> c = cache(wired);
    CompletableFuture<Integer> get = inThread(() -> c.get(KEY));
    awaitLatch(loader.started);
    AtomicReference<Thread> thread = new AtomicReference<>();
    CompletableFuture<Boolean> putIfAbsent = inThread(() -> {
      thread.set(Thread.currentThread());
      return c.putIfAbsent(KEY, PUT);
    });
    waitFor("putIfAbsent waits for the load", () -> thread.get() != null &&
      thread.get().isAlive() && thread.get().getState() == Thread.State.WAITING);
    assertThat(putIfAbsent).isNotDone();
    loader.release.countDown();
    assertThat(result(get)).isEqualTo(LOADED);
    assertThat(result(putIfAbsent)).isFalse();
    assertThat(c.peek(KEY)).isEqualTo(LOADED);
  }

  /**
   * A put does not neutralise a compute, it waits.
   */
  @Test
  public void putWaitsForCompute() throws Exception {
    Cache<Integer, Integer> c = builder().build();
    CountDownLatch started = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    CompletableFuture<Integer> compute = inThread(() -> c.computeIfAbsent(KEY, k -> {
      started.countDown();
      try {
        awaitLatch(release);
      } catch (InterruptedException ex) {
        throw new RuntimeException(ex);
      }
      return LOADED;
    }));
    awaitLatch(started);
    AtomicReference<Thread> thread = new AtomicReference<>();
    CompletableFuture<Void> put = inThread(() -> {
      thread.set(Thread.currentThread());
      c.put(KEY, PUT);
      return null;
    });
    waitFor("put waits for the compute", () -> thread.get() != null &&
      thread.get().isAlive() && thread.get().getState() == Thread.State.WAITING);
    release.countDown();
    assertThat(result(compute)).isEqualTo(LOADED);
    result(put);
    assertThat(c.peek(KEY)).isEqualTo(PUT);
  }

  @Test
  public void loaderExceptionDuringPut() throws Exception {
    loaderExceptionDuringWrite(false, true);
  }

  @Test
  public void loaderExceptionDuringPutWired() throws Exception {
    loaderExceptionDuringWrite(true, true);
  }

  @Test
  public void loaderExceptionDuringRemove() throws Exception {
    loaderExceptionDuringWrite(false, false);
  }

  @Test
  public void loaderExceptionDuringRemoveWired() throws Exception {
    loaderExceptionDuringWrite(true, false);
  }

  /**
   * The loader throws after a put or remove neutralised the load: the get returns the put
   * value, or the exception after a remove. Nothing is stored.
   */
  private void loaderExceptionDuringWrite(boolean wired, boolean put) throws Exception {
    CountDownLatch started = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    Cache2kBuilder<Integer, Integer> b = builder().loader(key -> {
      started.countDown();
      awaitLatch(release);
      throw new IllegalStateException("load");
    });
    if (wired) {
      withListeners(b);
    }
    Cache<Integer, Integer> c = b.build();
    CompletableFuture<Integer> get = inThread(() -> c.get(KEY));
    awaitLatch(started);
    if (put) {
      writeDoesNotWait(() -> c.put(KEY, PUT));
    } else {
      writeDoesNotWait(() -> c.remove(KEY));
    }
    release.countDown();
    if (put) {
      assertThat(result(get)).isEqualTo(PUT);
      assertThat(c.peek(KEY)).isEqualTo(PUT);
    } else {
      assertThatCode(() -> result(get))
        .isInstanceOf(ExecutionException.class)
        .hasCauseInstanceOf(CacheLoaderException.class);
      assertThat(c.containsKey(KEY)).isFalse();
    }
  }

  @Test
  public void nullLoadedDuringRemove() throws Exception {
    nullLoadedDuringRemove(false);
  }

  @Test
  public void nullLoadedDuringRemoveWired() throws Exception {
    nullLoadedDuringRemove(true);
  }

  /**
   * The loader returns null, which is not permitted. After a remove neutralised the load,
   * the get yields the exception, like without the remove.
   */
  private void nullLoadedDuringRemove(boolean wired) throws Exception {
    CountDownLatch started = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    Cache2kBuilder<Integer, Integer> b = builder().loader(key -> {
      started.countDown();
      awaitLatch(release);
      return null;
    });
    if (wired) {
      withListeners(b);
    }
    Cache<Integer, Integer> c = b.build();
    CompletableFuture<Integer> get = inThread(() -> c.get(KEY));
    awaitLatch(started);
    writeDoesNotWait(() -> c.remove(KEY));
    release.countDown();
    assertThatCode(() -> result(get))
      .isInstanceOf(ExecutionException.class)
      .hasCauseInstanceOf(CacheLoaderException.class);
    assertThat(c.containsKey(KEY)).isFalse();
  }

  @Test
  public void putWaitsForEntryProcessorLoad() throws Exception {
    putWaitsForEntryProcessorLoad(false);
  }

  @Test
  public void putWaitsForEntryProcessorLoadWired() throws Exception {
    putWaitsForEntryProcessorLoad(true);
  }

  /**
   * An entry processor continues with the loaded value, so a put waits for it.
   */
  private void putWaitsForEntryProcessorLoad(boolean wired) throws Exception {
    Cache<Integer, Integer> c = cache(wired);
    CompletableFuture<Integer> invoke =
      inThread(() -> c.invoke(KEY, e -> e.load().getValue()));
    awaitLatch(loader.started);
    AtomicReference<Thread> thread = new AtomicReference<>();
    CompletableFuture<Void> put = inThread(() -> {
      thread.set(Thread.currentThread());
      c.put(KEY, PUT);
      return null;
    });
    waitFor("put waits for the entry processor", () -> thread.get() != null &&
      thread.get().isAlive() && thread.get().getState() == Thread.State.WAITING);
    loader.release.countDown();
    assertThat(result(invoke)).isEqualTo(LOADED);
    result(put);
    assertThat(c.peek(KEY)).isEqualTo(PUT);
  }

  /**
   * The put fails in the writer, so the entry gets no data. The get returns its loaded value,
   * which is not stored.
   */
  @Test
  public void writerFailsDuringLoad() throws Exception {
    Cache<Integer, Integer> c = withListeners(builder())
      .loader(loader)
      .writer(new CacheWriter<Integer, Integer>() {
        @Override
        public void write(Integer key, Integer value) {
          throw new IllegalStateException("writer");
        }

        @Override
        public void delete(Integer key) { }
      })
      .build();
    CompletableFuture<Integer> get = inThread(() -> c.get(KEY));
    awaitLatch(loader.started);
    CompletableFuture<Void> put = inThread(() -> {
      c.put(KEY, PUT);
      return null;
    });
    assertThatCode(() -> result(put))
      .isInstanceOf(ExecutionException.class)
      .hasCauseInstanceOf(CacheWriterException.class);
    loader.release.countDown();
    assertThat(result(get)).isEqualTo(LOADED);
    assertThat(c.containsKey(KEY)).isFalse();
    assertThat(events).isEmpty();
  }

  /** Writer that blocks the first write until released */
  static class BlockingWriter implements CacheWriter<Integer, Integer> {
    final CountDownLatch started = new CountDownLatch(1);
    final CountDownLatch release = new CountDownLatch(1);
    final AtomicInteger writes = new AtomicInteger();

    @Override
    public void write(Integer key, Integer value) throws Exception {
      if (writes.incrementAndGet() == 1) {
        started.countDown();
        awaitLatch(release);
      }
    }

    @Override
    public void delete(Integer key) { }
  }

  /**
   * The loader returns while the put is still in the writer. The get waits for the put
   * and returns the put value.
   */
  @Test
  public void loadCompletesWhileWriterRuns() throws Exception {
    BlockingWriter writer = new BlockingWriter();
    Cache<Integer, Integer> c = withListeners(builder()).loader(loader).writer(writer).build();
    CompletableFuture<Integer> get = inThread(() -> c.get(KEY));
    awaitLatch(loader.started);
    CompletableFuture<Void> put = inThread(() -> {
      c.put(KEY, PUT);
      return null;
    });
    awaitLatch(writer.started);
    loader.release.countDown();
    writer.release.countDown();
    result(put);
    assertThat(result(get)).isEqualTo(PUT);
    assertThat(c.peek(KEY)).isEqualTo(PUT);
    assertThat(writer.writes.get()).as("loaded value not written").isEqualTo(1);
    assertThat(events).containsExactly("created " + PUT);
  }

  /** Async loader that keeps the callback for the test */
  static class CapturingAsyncLoader implements AsyncCacheLoader<Integer, Integer> {
    final CountDownLatch started = new CountDownLatch(1);
    final AtomicReference<Callback<Integer>> callback = new AtomicReference<>();

    @Override
    public void load(Integer key, Context<Integer, Integer> context,
                     Callback<Integer> callback) {
      this.callback.set(callback);
      started.countDown();
    }
  }

  @Test
  public void asyncLoaderCallbackAfterPut() throws Exception {
    CapturingAsyncLoader asyncLoader = new CapturingAsyncLoader();
    Cache<Integer, Integer> c = withListeners(builder()).loader(asyncLoader).build();
    CompletableFuture<Integer> get = inThread(() -> c.get(KEY));
    awaitLatch(asyncLoader.started);
    writeDoesNotWait(() -> c.put(KEY, PUT));
    assertThat(get).isNotDone();
    AsyncCacheLoader.Callback<Integer> callback = asyncLoader.callback.get();
    callback.onLoadSuccess(LOADED);
    assertThat(result(get)).isEqualTo(PUT);
    assertThat(c.peek(KEY)).isEqualTo(PUT);
    assertThatCode(() -> callback.onLoadSuccess(LOADED))
      .as("duplicate callback")
      .isInstanceOf(IllegalStateException.class);
    assertThat(events).containsExactly("created " + PUT);
  }

  /**
   * The async loader completes while the put is in the writer. The callback does not wait,
   * the get completes after the put.
   */
  @Test
  public void asyncLoaderCallbackWhileWriterRuns() throws Exception {
    CapturingAsyncLoader asyncLoader = new CapturingAsyncLoader();
    BlockingWriter writer = new BlockingWriter();
    Cache<Integer, Integer> c =
      withListeners(builder()).loader(asyncLoader).writer(writer).build();
    CompletableFuture<Integer> get = inThread(() -> c.get(KEY));
    awaitLatch(asyncLoader.started);
    CompletableFuture<Void> put = inThread(() -> {
      c.put(KEY, PUT);
      return null;
    });
    awaitLatch(writer.started);
    asyncLoader.callback.get().onLoadFailure(new IllegalStateException("load"));
    assertThat(get).isNotDone();
    writer.release.countDown();
    result(put);
    assertThat(result(get)).isEqualTo(PUT);
    assertThat(c.peek(KEY)).isEqualTo(PUT);
  }

  @Test
  public void refreshNeutralizedByPut() throws Exception {
    refreshNeutralizedByPut(false);
  }

  @Test
  public void refreshNeutralizedByPutWired() throws Exception {
    refreshNeutralizedByPut(true);
  }

  /**
   * A put during a refresh: the refreshed value is not stored.
   */
  private void refreshNeutralizedByPut(boolean wired) throws Exception {
    SimulatedClock clock = new SimulatedClock(true, 1000);
    CountDownLatch refreshStarted = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    AtomicInteger calls = new AtomicInteger();
    Cache2kBuilder<Integer, Integer> b = builder()
      .timeReference(clock)
      .scheduler(clock)
      .timerLag(0, TimeUnit.MILLISECONDS)
      .expireAfterWrite(1000, TimeUnit.MILLISECONDS)
      .refreshAheadPolicy(RefreshAheadPolicy.LEGACY_DEFAULT)
      .loader(key -> {
        if (calls.incrementAndGet() == 2) {
          refreshStarted.countDown();
          awaitLatch(release);
        }
        return LOADED + calls.get();
      });
    if (wired) {
      withListeners(b);
    }
    Cache<Integer, Integer> c = b.build();
    assertThat(c.get(KEY)).isEqualTo(LOADED + 1);
    clock.sleep(1000);
    awaitLatch(refreshStarted);
    writeDoesNotWait(() -> c.put(KEY, PUT));
    release.countDown();
    waitFor("refresh completed", () -> getInfo().getRefreshCount() == 1);
    assertThat(c.peek(KEY)).isEqualTo(PUT);
    assertThat(calls.get()).isEqualTo(2);
    if (wired) {
      assertThat(events).containsExactly("created " + (LOADED + 1), "updated " + PUT);
    }
  }

}
