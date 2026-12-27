package com.immichframe.app

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class RetryTest {

    private val album = AlbumAssets("Album", listOf(AssetDto(id = "a", type = "IMAGE")))

    @Test
    fun `two failures and then success gives the album`() = runTest {
        var calls = 0
        val errors = mutableListOf<String?>()

        val result = retryWithBackoff(onError = { errors += it.message }) {
            calls++
            if (calls <= 2) throw IOException("no wifi $calls")
            album
        }

        assertEquals(album, result)
        assertEquals(listOf<String?>("no wifi 1", "no wifi 2"), errors)
        assertEquals(15_000L, currentTime)
    }

    @Test
    fun `wait time grows to one minute and stays there`() = runTest {
        val attempts = mutableListOf<Long>()
        retryWithBackoff(onError = {}) {
            attempts += currentTime
            if (attempts.size < 7) throw IOException()
        }
        assertEquals(listOf(5L, 10L, 20L, 40L, 60L, 60L), attempts.zipWithNext { a, b -> (b - a) / 1000 })
    }

    @Test
    fun `cancellation is passed on without a retry`() = runTest {
        var calls = 0
        try {
            retryWithBackoff(onError = { fail("cancellation is not an error") }) {
                calls++
                throw CancellationException("screen closed")
            }
            fail("expected cancellation")
        } catch (e: CancellationException) {
            assertEquals("screen closed", e.message)
        }
        assertEquals(1, calls)
    }
}
