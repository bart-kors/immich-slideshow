package com.immichframe.app

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

class AlbumRefreshTest {

    private fun assets(vararg ids: String) = ids.map { AssetDto(id = it, type = "IMAGE") }
    private fun List<AssetDto>.ids() = map { it.id }

    @Test
    fun `current photo comes first and its neighbours stay in place`() {
        val old = assets("a", "b", "c", "d", "e")
        val fresh = assets("new1", "e", "d", "c", "b", "a", "new2")

        repeat(20) { seed ->
            val merged = mergeRefreshedAssets(old, fresh, currentIndex = 2, random = Random(seed)).ids()

            assertEquals("c", merged.first())
            assertEquals("d", merged[1])
            assertEquals("b", merged.last())
            assertEquals(fresh.ids().sorted(), merged.sorted())
        }
    }

    @Test
    fun `removed photos disappear except the one on screen`() {
        val merged = mergeRefreshedAssets(assets("a", "b", "c", "d"), assets("a", "d"), currentIndex = 1)
        assertEquals(listOf("b", "d", "a"), merged.ids())
    }

    @Test
    fun `unchanged album keeps the same order from the current photo`() {
        val old = assets("a", "b", "c")
        assertEquals(listOf("b", "c", "a"), mergeRefreshedAssets(old, assets("c", "a", "b"), currentIndex = 1).ids())
    }

    @Test
    fun `new photos join a one photo album`() {
        val merged = mergeRefreshedAssets(assets("a"), assets("b", "a"), currentIndex = 0)
        assertEquals(listOf("a", "b"), merged.ids())
    }

    @Test
    fun `empty lists`() {
        assertEquals(emptyList<AssetDto>(), mergeRefreshedAssets(assets("a"), emptyList(), currentIndex = 0))
        assertEquals(listOf("a"), mergeRefreshedAssets(emptyList(), assets("a"), currentIndex = 0).ids())
    }
}
