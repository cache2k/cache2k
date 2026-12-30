// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.core;

import org.cache2k.api.CacheClosedException;

import java.util.HashMap;
import java.util.Iterator;
import java.util.NoSuchElementException;

/**
 * Iterator over all cache entries.
 *
 * <p>Hash expansion: During the iteration a hash expansion may happen, which means every
 * entry is rehashed. In this case it is most likely that entries are missed.
 * If an expansion occurred, the iteration will restart from the beginning. To ensure that every
 * entry is only iterated once, the iterator has an internal bookkeeping, what was previously
 * iterated.
 *
 * <p>Clear: A clear operation stops current iterations.
 *
 * <p>Close: A close operation will stop the iteration and yield a {@link CacheClosedException}
 *
 * @author Jens Wilke
 */
public class ConcurrentEntryIterator<K, V> implements Iterator<Entry<K, V>> {

  private final HeapCache<K, V> cache;
  private Entry<K, V> lastEntry = null;
  private Entry<K, V> nextEntry = null;
  private long clearCount;
  private HashTable<K, V> hash;
  private Entry<K, V>[] hashArray;
  private HashMap<K, K> seen = new HashMap<>();

  public ConcurrentEntryIterator(HeapCache<K, V> cache) {
    this.cache = cache;
    hash = this.cache.hash;
    switchAndCheckAbort();
  }

  @Override
  public boolean hasNext() {
    return (nextEntry = nextEntry()) != null;
  }

  @Override
  public Entry<K, V> next() {
    assert lastEntry == null || seen == null || seen.containsKey(cache.keyObjFromEntry(lastEntry));
    if (nextEntry != null) {
      Entry<K, V> e = nextEntry;
      nextEntry = null;
      return e;
    }
    Entry<K, V> e = nextEntry();
    if (e == null) {
      throw new NoSuchElementException("not available");
    }
    return e;
  }

  @Override
  public void remove() {
    throw new UnsupportedOperationException();
  }

  /** Used by the storage code to filter out already iterated keys */
  public boolean hasBeenIterated(K key, @SuppressWarnings("UnusedParameters") int hashCode) {
    return seen.containsKey(key);
  }

  /**
   * Mark the key as returned by the iteration to suppress doubled iterations when we
   * need to scan throw twice ore more, e.g. in case of a hash table expansion.
   *
   * @param key key object
   * @param hashCode corresponding modified hash, unused but we keep it if we want to switch to
   *                  a more efficient hash table
   */
  public void markIterated(K key, @SuppressWarnings("UnusedParameters") int hashCode) {
    seen.put(key, key);
  }

  private Entry<K, V> nextEntry() {
    Entry<K, V> e;
    if (hashArray == null) {
      return null;
    }
    if (needsAbort()) {
      if (hash != null && cache.isClosed()) {
        clearOutReferences();
        throw new CacheClosedException(cache);
      }
      clearOutReferences();
      return null;
    }
    int idx = 0;
    if (lastEntry != null) {
      e = lastEntry.another;
      if (e != null) {
        e = checkIteratedOrNext(e);
        if (e != null) {
          lastEntry = e;
          return e;
        }
      }
      idx = (cache.spreadHashFromEntry(lastEntry) & (hashArray.length - 1)) + 1;
    }
    for (;;) {
      if (idx >= hashArray.length) {
        if (switchAndCheckAbort()) {
          return null;
        }
        idx = 0;
      }
      e = hashArray[idx];
      if (e != null) {
        e = checkIteratedOrNext(e);
        if (e != null) {
          lastEntry = e;
          return e;
        }
      }
      idx++;
    }
  }

  private boolean needsAbort() {
    return clearCount != hash.getClearOrCloseCount();
  }

  private Entry<K, V> checkIteratedOrNext(Entry<K, V> e) {
    assert e != null;
    do {
      K key = cache.keyObjFromEntry(e);
      boolean notYetIterated = !seen.containsKey(key);
      if (notYetIterated) {
        markIterated(key, cache.spreadHashFromEntry(e));
        return e;
      }
      e = e.another;
    } while (e != null);
    return null;
  }

  /**
   * Check for expansion and abort criteria.
   *
   * @return true, if iteration should abort
   */
  private boolean switchAndCheckAbort() {
    if (Thread.holdsLock(cache.lock)) {
      return switchCheckAndAbortLocked();
    }
    return cache.executeWithGlobalLock(this::switchCheckAndAbortLocked);
  }

  /**
   * Check for expansion and abort criteria.
   *
   * @return true, if iteration should abort
   */
  private Boolean switchCheckAndAbortLocked() {
    if (!hasExpansionOccurred()) {
      clearOutReferences();
      return true;
    }
    hashArray = hash.getEntries();
    clearCount = hash.getClearOrCloseCount();
    boolean cacheClosed = hashArray == null;
    if (cacheClosed) {
      clearOutReferences();
      throw new CacheClosedException(cache);
    }
    return false;
  }

  /**
   * At the end or at an iteration abort, clear the references. This is a memory leak protection:
   * if this is not happening a kept reference to an iterator may prevent the whole cache from
   * being garbage collected.
   */
  private void clearOutReferences() {
    hash = null;
    hashArray = null;
    seen = null;
  }

  /**
   * True if hash table expanded while iterating. Triggers another
   * scan over the hash tables. True also before first run.
   */
  private boolean hasExpansionOccurred() {
    return hashArray != hash.getEntries();
  }

}
