package com.immichframe.app

import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImmichClientTest {

    @Test
    fun `album search sends the default values Immich needs`() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse(body = """{"assets":{"items":[],"nextPage":null}}"""))
            server.start()

            ImmichClient()
                .api(server.url("/").toString(), "test-key")
                .searchAlbumAssets(MetadataSearchDto(albumIds = listOf("album-1")))

            val request = server.takeRequest()
            assertEquals("test-key", request.headers["x-api-key"])
            val body = request.body!!.utf8()
            assertTrue(body, body.contains("\"withExif\":true"))
            assertTrue(body, body.contains("\"size\":1000"))
        }
    }
}
