package com.immichframe.app

import android.content.ContextWrapper
import coil3.annotation.ExperimentalCoilApi
import coil3.network.CacheStrategy.ReadResult
import coil3.network.CacheStrategy.WriteResult
import coil3.network.NetworkRequest
import coil3.network.NetworkResponse
import coil3.request.Options
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoilApi::class)
class SuccessOnlyCacheStrategyTest {

    private val options = Options(ContextWrapper(null))
    private val request = NetworkRequest("http://localhost/api/assets/a/thumbnail")

    private suspend fun write(code: Int, cached: NetworkResponse? = null): WriteResult =
        SuccessOnlyCacheStrategy.write(cached, request, NetworkResponse(code = code), options)

    @Test
    fun `error responses are not written to the disk cache`() = runTest {
        for (code in listOf(300, 301, 401, 404, 405, 410, 414, 500, 501, 503, 504)) {
            assertEquals("$code", WriteResult.DISABLED, write(code))
        }
    }

    @Test
    fun `images are written to the disk cache`() = runTest {
        assertEquals(200, write(200).response?.code)
        assertEquals(304, write(304, cached = NetworkResponse(code = 200)).response?.code)
    }

    @Test
    fun `a cached error is requested again`() = runTest {
        val result = SuccessOnlyCacheStrategy.read(NetworkResponse(code = 404), request, options)
        assertEquals(ReadResult(request), result)
    }

    @Test
    fun `a cached image is served from disk`() = runTest {
        for (code in listOf(200, 304)) {
            val cached = NetworkResponse(code = code)
            assertEquals(ReadResult(cached), SuccessOnlyCacheStrategy.read(cached, request, options))
        }
    }
}
