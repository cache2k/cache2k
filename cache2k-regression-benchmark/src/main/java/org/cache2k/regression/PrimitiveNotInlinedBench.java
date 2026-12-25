// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

package org.cache2k.regression;

import org.openjdk.jmh.annotations.Fork;

/**
 * The benchmarks of {@link PrimitiveBench}, with the {@code get} and {@code put} methods of the
 * heap caches not inlined into the caller, like a cache call deep in an application, where call
 * depth or the inlining budget stop the inlining. A boxed key then escapes into the call and is
 * allocated; inlined, escape analysis may remove the boxing. Both, the boxed and the primitive
 * methods, are excluded, so the comparison is fair. Run with the JMH profiler {@code gc}, which
 * reports the allocated bytes per operation ({@code gc.alloc.rate.norm}).
 *
 * <p>The JVM options are in {@link Fork#jvmArgsAppend()}: the JMH option
 * {@code -jvmArgsAppend} replaces them, add more options with {@code -jvmArgsPrepend}.
 */
@Fork(jvmArgsAppend = {
  "-XX:CompileCommand=quiet",
  "-XX:CompileCommand=dontinline,org.cache2k.core.HeapCache::get",
  "-XX:CompileCommand=dontinline,org.cache2k.core.HeapCache::put",
  "-XX:CompileCommand=dontinline,org.cache2k.core.IntHeapCache::get",
  "-XX:CompileCommand=dontinline,org.cache2k.core.IntHeapCache::put",
  "-XX:CompileCommand=dontinline,org.cache2k.core.LongHeapCache::get",
  "-XX:CompileCommand=dontinline,org.cache2k.core.LongHeapCache::put"})
public class PrimitiveNotInlinedBench extends PrimitiveBench { }
