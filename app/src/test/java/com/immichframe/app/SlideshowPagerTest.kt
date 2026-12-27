package com.immichframe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SlideshowPagerTest {

    @Test
    fun `asset index wraps around on both sides of the start page`() {
        val indexes = (94..106).map { assetIndexFor(page = it, startPage = 100, count = 3) }
        assertEquals(listOf(0, 1, 2, 0, 1, 2, 0, 1, 2, 0, 1, 2, 0), indexes)
    }

    @Test
    fun `asset index stays in range at the ends of the pager`() {
        val start = SlideshowDefaults.PAGER_VIRTUAL_COUNT / 2
        for (page in listOf(0, SlideshowDefaults.PAGER_VIRTUAL_COUNT - 1)) {
            assertTrue(assetIndexFor(page, start, 733) in 0 until 733)
        }
    }

    @Test
    fun `empty album maps to index zero`() {
        assertEquals(0, assetIndexFor(page = 5, startPage = 2, count = 0))
    }

    @Test
    fun `slideshow runs for years before the last page`() {
        val pagesAhead = (SlideshowDefaults.PAGER_VIRTUAL_COUNT / 2).toLong()
        val days = pagesAhead * SlideshowDefaults.SLIDE_INTERVAL_MS / 86_400_000L
        assertTrue("$days days", days > 365 * 10)
    }

    @Test
    fun `video buffer leaves room for photos on a small heap`() {
        val mb = 1024 * 1024
        assertEquals(12 * mb, videoBufferBytes(48L * mb))
        assertEquals(32 * mb, videoBufferBytes(512L * mb))
    }
}
