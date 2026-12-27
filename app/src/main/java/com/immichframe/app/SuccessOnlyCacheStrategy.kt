package com.immichframe.app

import coil3.annotation.ExperimentalCoilApi
import coil3.network.CacheStrategy
import coil3.network.CacheStrategy.ReadResult
import coil3.network.CacheStrategy.WriteResult
import coil3.network.NetworkRequest
import coil3.network.NetworkResponse
import coil3.request.Options

/**
 * Coil 3 also keeps some error responses, such as 404, in its disk cache and
 * never asks for them again. Immich answers 404 until it has generated a
 * thumbnail, so only real images may be cached.
 */
@OptIn(ExperimentalCoilApi::class)
object SuccessOnlyCacheStrategy : CacheStrategy {

    override suspend fun read(
        cacheResponse: NetworkResponse,
        networkRequest: NetworkRequest,
        options: Options,
    ): ReadResult =
        if (cacheResponse.isCacheable()) {
            CacheStrategy.DEFAULT.read(cacheResponse, networkRequest, options)
        } else {
            ReadResult(networkRequest)
        }

    override suspend fun write(
        cacheResponse: NetworkResponse?,
        networkRequest: NetworkRequest,
        networkResponse: NetworkResponse,
        options: Options,
    ): WriteResult =
        if (networkResponse.isCacheable()) {
            CacheStrategy.DEFAULT.write(cacheResponse, networkRequest, networkResponse, options)
        } else {
            WriteResult.DISABLED
        }

    private fun NetworkResponse.isCacheable() = code in 200..299 || code == 304
}
