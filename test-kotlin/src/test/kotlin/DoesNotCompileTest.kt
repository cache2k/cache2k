// SPDX-FileCopyrightText: 2026 headissue GmbH, Jens Wilke and Contributors
// SPDX-License-Identifier: Apache-2.0

import org.cache2k.api.Cache2kBuilder

/**
 * Various expressions that are assigned to a wrong type to check
 * which type Kotlin is deriving from the Java code. In general we
 * look out that Kotlin is not assuming platform types (Int!) and
 * is not allowing us to set null values or keys.
 *
 * @author Jens Wilke
 */
class DoesNotCompileTest {

    // comment out the start of comment below and check compiler warnings
    /*
    fun basicProperties() {
        var xy: Xy
        val cache = object : Cache2kBuilder<Int, Int>() { }.build()
        xy = cache.name
        xy = cache.toString()
    }

    fun getSet() {
        var xy: Xy
        val cache = object : Cache2kBuilder<Int, Int>() { }.build()
        cache.put(null, 123)
        cache.put(213, null)
        xy = cache.get(123)
    }

    /**
     * Compile errors since JSpecify @NullMarked, previously NPE at runtime,
     * see https://youtrack.jetbrains.com/issue/KT-43262
     */
    fun nullKeys() {
        val cache = object : Cache2kBuilder<Int, Int>() { }.build()
        cache.putAll(mapOf(Pair(null, 123)))
        val cache2 = object : Cache2kBuilder<Int?, Int>() { }.build()
    }

    /**
     * Null values are not supported since cache2k 3.0
     */
    fun nullValues() {
        val cache = object : Cache2kBuilder<Int, String?>() { }.build()
    }

    fun entryProcessor() {
        var xy: Xy
        val cache = object : Cache2kBuilder<Int, Int>() { }.build()
        xy = cache.invoke(123) { e -> e.value }
        xy = cache.invoke(123) { e -> e.value }
        xy = cache.invoke(123) { e -> 123 }
    }
    // */
}

class Xy { }
