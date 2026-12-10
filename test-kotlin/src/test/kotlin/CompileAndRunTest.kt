// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.cache2k.AbstractCache
import org.cache2k.Cache
import org.cache2k.Cache2kBuilder
import org.junit.jupiter.api.Test
import java.util.concurrent.ConcurrentHashMap
import java.util.function.Consumer

/**
 * @author Jens Wilke
 */
class CompileAndRunTest {

    /**
     * Kotlin bug https://youtrack.jetbrains.com/issue/KT-43262
     */
    @Test
    fun test() {
        assertThatCode {
            val cache = object : Cache2kBuilder<Int, Int>() { }.build()
            cache.put(1, 1)
            val map: MutableMap<Int, Int> = cache.asMap()
            map.entries.forEach(Consumer { t -> t.setValue(123) })
            // compile error:
            //- map.entries.forEach(Consumer { t -> t.setValue(null) })
            // compiles, expected: compile error
            cache.asMap().entries.forEach(Consumer { t -> t.setValue(null) })
        }.isInstanceOf(NullPointerException::class.java)
    }

    /**
     * CHM does not support null keys, but we can declare it
     */
    @Test
    fun concurrentHashMap() {
        assertThatCode {
            val map = ConcurrentHashMap<Int?, Int>()
            map.putAll(mapOf(Pair(null, 123)))
        }.isInstanceOf(NullPointerException::class.java)
    }

    @Test
    fun cacheWithJavaTypes() {
        val cache: Cache<Int, Int> =
            Cache2kBuilder.of(Int::class.java, Int::class.java)
                    .build()
    }

    @Test
    fun entryProcessor() {
        val cache = object : Cache2kBuilder<Int, Int>() { }.build()
        val value1: Int? = cache.invoke(123) { e -> e.value }
        val value2: Int? = cache.invoke(123) { e -> e.value }
        // unfortunately we need to use Int? here
        val value3: Int? = cache.invoke(123) { e -> 123 }
    }

    @Test
    fun abstractCacheChild() {
        val cache = EverMissingCache<Int, Int>()
        val actual = cache.peek(0)
        assertThat(actual).isNull()
    }

    /**
     * Prior https://github.com/cache2k/cache2k/pull/193 it was not possible to write such cache in Kotlin,
     * inheriting AbstractCache, because of missing @Nullable annotations
     */
    private class EverMissingCache<K : Any, V : Any> : AbstractCache<K, V>() {
        override fun peek(key: K): V? = null
        override fun get(key: K): V? = null
    }

}