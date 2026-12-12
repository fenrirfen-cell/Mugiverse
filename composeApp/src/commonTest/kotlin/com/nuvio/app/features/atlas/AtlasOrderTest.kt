package com.nuvio.app.features.atlas

import kotlin.test.Test
import kotlin.test.assertEquals

class AtlasOrderTest {
    @Test
    fun movingWithRecapsHiddenKeepsTheHiddenRecapInPlace() {
        val full = listOf("s1", "recap", "s2", "movie", "s3")
        val visible = listOf("s1", "s2", "movie", "s3")
        // move "movie" up: it swaps with s2 only; the recap stays between s1 and the next entry
        assertEquals(listOf("s1", "recap", "movie", "s2", "s3"), AtlasStore.moved(full, visible, 2, up = true))
        assertEquals(listOf("s1", "recap", "s2", "s3", "movie"), AtlasStore.moved(full, visible, 2, up = false))
    }

    @Test
    fun movingPastTheEndsChangesNothing() {
        val keys = listOf("a", "b")
        assertEquals(keys, AtlasStore.moved(keys, keys, 0, up = true))
        assertEquals(keys, AtlasStore.moved(keys, keys, 1, up = false))
    }
}
