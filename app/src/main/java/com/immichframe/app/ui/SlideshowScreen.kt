package com.immichframe.app.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.immichframe.app.R
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.request.transformations
import coil3.size.Scale
import com.immichframe.app.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext

// How much of the next video to warm into the disk cache ahead of playback.
// Enough to cover MediaCodec init + the first seconds so the slide starts from
// disk instead of a cold network fetch, without prefetching whole large files.
private const val VIDEO_PREFETCH_BYTES = 16L * 1024 * 1024 // 16 MB

private val SLIDE_INTERVAL_MS = SlideshowDefaults.SLIDE_INTERVAL_MS
private val CONTROLS_TIMEOUT_MS = SlideshowDefaults.CONTROLS_TIMEOUT_MS
private val HINT_TIMEOUT_MS = SlideshowDefaults.HINT_TIMEOUT_MS
private val PAGER_VIRTUAL_COUNT = SlideshowDefaults.PAGER_VIRTUAL_COUNT

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun SlideshowScreen(
    albumId: String,
    serverUrl: String,
    apiKey: String,
    immichRepository: ImmichRepository,
    uiSettings: SlideshowUiSettings,
    onExit: () -> Unit,
) {
    val blurredBackground = uiSettings.blurredBackground
    val cropLandscape = uiSettings.cropLandscape
    val kenBurnsEffect = uiSettings.kenBurnsEffect
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var assets by remember { mutableStateOf<List<AssetDto>?>(null) }
    var albumName by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val controls = remember { com.immichframe.app.ui.slideshow.ControlsState() }
    val showControls = controls.showControls
    val showHint = controls.showHint
    val interactionNonce = controls.interactionNonce
    var videoPaused by remember { mutableStateOf(false) }
    var videoMuted by remember { mutableStateOf(true) }

    // Page that shows assets[0]. Moves to the current page when the album is refreshed.
    var pagerStartPage by remember { mutableIntStateOf(PAGER_VIRTUAL_COUNT / 2) }
    val pagerState = rememberPagerState(initialPage = pagerStartPage) { PAGER_VIRTUAL_COUNT }
    val assetCount = assets?.size ?: 0
    val currentIndex = assetIndexFor(pagerState.currentPage, pagerStartPage, assetCount)
    val nextIndex = if (assetCount == 0) 0 else (currentIndex + 1) % assetCount

    val crossfadeAlpha = remember { Animatable(0f) }
    var autoAdvancing by remember { mutableStateOf(false) }

    val immichClient: ImmichClient = org.koin.compose.koinInject()
    val okHttp = remember(immichClient, apiKey) { immichClient.mediaHttp(apiKey) }
    val imageLoaderProvider: ImageLoaderProvider = org.koin.compose.koinInject()
    val imageLoader = remember(apiKey) { imageLoaderProvider.get(apiKey) }

    LaunchedEffect(albumId, serverUrl, apiKey) {
        assets = null
        error = null
        val loaded = retryWithBackoff(onError = { error = it.message ?: it.toString() }) {
            immichRepository.loadAlbumAssets(serverUrl, apiKey, albumId)
        }
        error = null
        albumName = loaded.albumName
        assets = loaded.assets
        // Not scrollToPage(): it waits for the pager, which an empty album never shows.
        pagerStartPage = pagerState.currentPage

        // Pick up new and removed photos quietly. A failed refresh keeps the old list.
        while (true) {
            delay(SlideshowDefaults.ALBUM_REFRESH_MS)
            val fresh = try {
                immichRepository.loadAlbumAssets(serverUrl, apiKey, albumId)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                continue
            }
            // Not in the middle of a swipe or crossfade: the next photo may change.
            snapshotFlow { autoAdvancing || pagerState.isScrollInProgress }.first { !it }
            val old = assets.orEmpty()
            val current = assetIndexFor(pagerState.currentPage, pagerStartPage, old.size)
            albumName = fresh.albumName
            assets = mergeRefreshedAssets(old, fresh.assets, current)
            pagerStartPage = pagerState.currentPage
        }
    }

    LaunchedEffect(pagerState.currentPage) {
        videoPaused = false
        videoMuted = true
    }

    BackHandler { onExit() }

    val advance: () -> Unit = {
        scope.launch {
            pagerState.animateScrollToPage(pagerState.currentPage + 1)
        }
    }
    // Called repeatedly by a finished video. The target is fixed to the page after
    // that video so a late call can never skip a slide, and a scroll that is
    // already running (a drag, or an earlier call) is left alone.
    val advanceFrom: (Int) -> Unit = { page ->
        if (pagerState.currentPage == page && !pagerState.isScrollInProgress) {
            scope.launch { pagerState.animateScrollToPage(page + 1) }
        }
    }
    val goPrevious: () -> Unit = {
        scope.launch {
            pagerState.animateScrollToPage(pagerState.currentPage - 1)
        }
    }

    val currentAsset = assets?.getOrNull(currentIndex)
    val nextAsset = assets?.getOrNull(nextIndex)

    // Prefetch the head of the next video into the shared disk cache while the
    // current slide shows, so video playback starts from disk instead of a cold
    // network fetch — the main lever against the startup buffering spinner.
    val nextVideoUrl = nextAsset
        ?.takeIf { it.assetType() == AssetType.VIDEO }
        ?.let { ImmichClient.videoPlaybackUrl(serverUrl, it.id) }
    LaunchedEffect(nextVideoUrl) {
        val url = nextVideoUrl ?: return@LaunchedEffect
        // runInterruptible so cancelling the effect (slide changed) aborts the
        // in-flight download instead of wasting the frame's bandwidth.
        val _ = runCatching {
            runInterruptible(Dispatchers.IO) {
                val source = CacheDataSource.Factory()
                    .setCache(VideoCache.get(context))
                    .setUpstreamDataSourceFactory(OkHttpDataSource.Factory(okHttp))
                    .createDataSource()
                CacheWriter(
                    source,
                    DataSpec.Builder().setUri(url).setLength(VIDEO_PREFETCH_BYTES).build(),
                    null,
                    null,
                ).cache()
            }
        }
    }

    // 30 s auto-advance timer (images only). Keyed on autoAdvancing so it starts
    // again when a swipe interrupts the crossfade and the page stays the same.
    LaunchedEffect(pagerState.currentPage, currentAsset?.id, autoAdvancing) {
        if (!autoAdvancing && currentAsset?.assetType() == AssetType.IMAGE) {
            delay(SLIDE_INTERVAL_MS)
            autoAdvancing = true
        }
    }

    // Crossfade driver: fade overlay in, snap pager forward, fade overlay out
    LaunchedEffect(autoAdvancing) {
        if (autoAdvancing) {
            val fromPage = pagerState.currentPage
            try {
                crossfadeAlpha.snapTo(0f)
                crossfadeAlpha.animateTo(1f, animationSpec = tween(800))
                // The user may have swiped on during the fade. scrollToPage throws
                // CancellationException when a finger is dragging the pager.
                if (pagerState.currentPage == fromPage) pagerState.scrollToPage(fromPage + 1)
            } finally {
                autoAdvancing = false
                crossfadeAlpha.snapTo(0f)
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        when {
            error != null -> ErrorState(error!!, onExit)
            assets == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Color.White)
            }
            assets!!.isEmpty() -> EmptyState(onExit)
            else -> SlideshowContent(
                assets = assets!!,
                pagerState = pagerState,
                pagerStartPage = pagerStartPage,
                serverUrl = serverUrl,
                imageLoader = imageLoader,
                okHttp = okHttp,
                videoPaused = videoPaused,
                videoMuted = videoMuted,
                onAdvanceFrom = advanceFrom,
                onTap = {
                    val isVideoNow = assets?.getOrNull(currentIndex)?.assetType() == AssetType.VIDEO
                    if (isVideoNow) videoPaused = !videoPaused
                    controls.onUserTap()
                },
                onSwipeUp = onExit,
                blurredBackground = blurredBackground,
                cropLandscape = cropLandscape,
                kenBurnsEffect = kenBurnsEffect,
            )
        }

        // Crossfade overlay for the 30s auto-advance: fades the next image in over the pager.
        // Uses the same blurred-bg + Fit-fg layering so the fade never shows black bars.
        if (autoAdvancing && nextAsset != null && nextAsset.assetType() == AssetType.IMAGE) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // Read in the draw phase so the fade does not recompose the screen.
                    .graphicsLayer { alpha = crossfadeAlpha.value },
            ) {
                if (blurredBackground) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(ImmichClient.thumbnailUrl(serverUrl, nextAsset.id))
                            .transformations(backgroundBlur(context))
                            .build(),
                        imageLoader = imageLoader,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                var isLandscape by remember(nextAsset.id) { mutableStateOf(false) }
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(ImmichClient.previewUrl(serverUrl, nextAsset.id))
                        .scale(Scale.FIT)
                        .build(),
                    imageLoader = imageLoader,
                    contentDescription = nextAsset.originalFileName,
                    contentScale = if (cropLandscape && isLandscape)
                        ContentScale.Crop else ContentScale.Fit,
                    onSuccess = { isLandscape = it.result.image.run { width > height } },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        val currentIsVideo = assets?.getOrNull(currentIndex)?.assetType() == AssetType.VIDEO

        AnimatedVisibility(
            visible = showControls,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            ControlsOverlay(
                albumName = albumName,
                onNext = {
                    advance()
                    controls.onUserNavigated()
                },
                onPrevious = {
                    goPrevious()
                    controls.onUserNavigated()
                },
            )
        }

        AnimatedVisibility(
            visible = showHint,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            HintOverlay(modifier = Modifier.fillMaxSize())
        }

        if (showControls) {
            LaunchedEffect(interactionNonce) {
                delay(CONTROLS_TIMEOUT_MS)
                controls.hideControls()
            }
        }

        if (showHint) {
            LaunchedEffect(showHint) {
                delay(HINT_TIMEOUT_MS)
                controls.hideHint()
            }
        }

        DateTimeOverlay(modifier = Modifier.align(Alignment.TopEnd))
        WeatherOverlay(
            latitude = uiSettings.weatherLatitude,
            longitude = uiSettings.weatherLongitude,
            modifier = Modifier.align(Alignment.TopStart),
        )

        if (!showHint) {
            assets?.getOrNull(currentIndex)?.let { current ->
                AssetMetaOverlay(asset = current, modifier = Modifier.align(Alignment.BottomCenter))
            }
        }

        if (currentIsVideo) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 10.dp, bottom = 10.dp)
                    .size(240.dp)
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = true)
                            down.consume()
                            val up = waitForUpOrCancellation()
                            if (up != null) {
                                up.consume()
                                videoMuted = !videoMuted
                            }
                        }
                    },
                contentAlignment = Alignment.BottomEnd,
            ) {
                Box(
                    modifier = Modifier
                        .size(58.dp)
                        .background(Color(0xCC000000), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (videoMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = if (videoMuted) stringResource(R.string.common_unmute) else stringResource(R.string.common_mute),
                        tint = Color.White,
                        modifier = Modifier.size(32.dp),
                    )
                }
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun SlideshowContent(
    assets: List<AssetDto>,
    pagerState: PagerState,
    pagerStartPage: Int,
    serverUrl: String,
    imageLoader: ImageLoader,
    okHttp: okhttp3.OkHttpClient,
    videoPaused: Boolean,
    videoMuted: Boolean,
    onAdvanceFrom: (page: Int) -> Unit,
    onTap: () -> Unit,
    onSwipeUp: () -> Unit,
    blurredBackground: Boolean,
    cropLandscape: Boolean,
    kenBurnsEffect: Boolean,
) {
    val n = assets.size
    val currentAsset = assets[assetIndexFor(pagerState.currentPage, pagerStartPage, n)]

    HorizontalPager(
        state = pagerState,
        modifier = Modifier.fillMaxSize(),
        beyondViewportPageCount = 1,
        key = { page -> page },
    ) { page ->
        val assetIndex = assetIndexFor(page, pagerStartPage, n)
        val asset = assets[assetIndex]
        val isCurrent = page == pagerState.currentPage
        SlideshowPage(
            asset = asset,
            isCurrent = isCurrent,
            serverUrl = serverUrl,
            imageLoader = imageLoader,
            okHttp = okHttp,
            videoPaused = videoPaused,
            videoMuted = videoMuted,
            onCompleted = { onAdvanceFrom(page) },
            onTap = onTap,
            onSwipeUp = onSwipeUp,
            blurredBackground = blurredBackground,
            cropLandscape = cropLandscape,
            kenBurnsEffect = kenBurnsEffect,
        )
    }

    if (currentAsset.assetType() == AssetType.OTHER) {
        LaunchedEffect(pagerState.currentPage) { onAdvanceFrom(pagerState.currentPage) }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun SlideshowPage(
    asset: AssetDto,
    isCurrent: Boolean,
    serverUrl: String,
    imageLoader: ImageLoader,
    okHttp: okhttp3.OkHttpClient,
    videoPaused: Boolean,
    videoMuted: Boolean,
    onCompleted: () -> Unit,
    onTap: () -> Unit,
    onSwipeUp: () -> Unit,
    blurredBackground: Boolean,
    cropLandscape: Boolean,
    kenBurnsEffect: Boolean,
) {
    val context = LocalContext.current
    when (asset.assetType()) {
        AssetType.IMAGE -> {
            val kenBurnsActive = kenBurnsEffect && isCurrent
            val kenBurnsProgress = remember(asset.id) { Animatable(0f) }
            val kenBurnsDir = remember(asset.id) {
                val r = kotlin.random.Random(asset.id.hashCode())
                val angle = r.nextFloat() * (2f * Math.PI.toFloat())
                Pair(kotlin.math.cos(angle), kotlin.math.sin(angle))
            }
            LaunchedEffect(asset.id, kenBurnsActive) {
                if (kenBurnsActive) {
                    kenBurnsProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(
                            durationMillis = SLIDE_INTERVAL_MS.toInt(),
                            easing = LinearEasing,
                        ),
                    )
                } else {
                    kenBurnsProgress.snapTo(0f)
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        indication = null,
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        onClick = onTap,
                    )
                    .pointerInput(asset.id) {
                        var totalY = 0f
                        val threshold = 120.dp.toPx()
                        detectVerticalDragGestures(
                            onDragStart = { totalY = 0f },
                            onDragEnd = { if (totalY <= -threshold) onSwipeUp() },
                            onDragCancel = { totalY = 0f },
                            onVerticalDrag = { _, dragAmount -> totalY += dragAmount },
                        )
                    },
            ) {
                if (blurredBackground) {
                    // Blurred fill background — same image cropped + blurred so there are no black bars.
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(ImmichClient.thumbnailUrl(serverUrl, asset.id))
                            .transformations(backgroundBlur(context))
                            .build(),
                        imageLoader = imageLoader,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                // Sharp foreground — Fit by default; Crop for landscape when the user opted in.
                var loaded by remember(asset.id) { mutableStateOf(false) }
                var isLandscape by remember(asset.id) { mutableStateOf(false) }
                // Coil does not retry by itself, which would leave the spinner until the next slide.
                var attempt by remember(asset.id) { mutableIntStateOf(0) }
                var failed by remember(asset.id, attempt) { mutableStateOf(false) }
                LaunchedEffect(asset.id, failed) {
                    if (failed) {
                        // After a Wi-Fi dropout the pool holds dead connections. Reusing them
                        // one by one would cost a full timeout each.
                        withContext(Dispatchers.IO) { okHttp.connectionPool.evictAll() }
                        delay(SlideshowDefaults.IMAGE_RETRY_MS)
                        attempt++
                    }
                }
                key(attempt) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(ImmichClient.previewUrl(serverUrl, asset.id))
                            .scale(Scale.FIT)
                            .crossfade(400)
                            .build(),
                        imageLoader = imageLoader,
                        contentDescription = asset.originalFileName,
                        contentScale = if (cropLandscape && isLandscape)
                            ContentScale.Crop else ContentScale.Fit,
                        onSuccess = {
                            isLandscape = it.result.image.run { width > height }
                            loaded = true
                        },
                        onError = { failed = true },
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                if (kenBurnsEffect) {
                                    val t = kenBurnsProgress.value
                                    val s = 1f + 0.15f * t
                                    scaleX = s
                                    scaleY = s
                                    // Pan within the safe area gained from the scale-up so no edge is exposed.
                                    val maxPanX = size.width * (s - 1f) * 0.5f
                                    val maxPanY = size.height * (s - 1f) * 0.5f
                                    translationX = kenBurnsDir.first * maxPanX * t
                                    translationY = kenBurnsDir.second * maxPanY * t
                                }
                            },
                    )
                }
                if (!loaded) SpinnerOverlay()
            }
        }
        AssetType.VIDEO -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        indication = null,
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        onClick = onTap,
                    )
                    .pointerInput(asset.id) {
                        var totalY = 0f
                        val threshold = 120.dp.toPx()
                        detectVerticalDragGestures(
                            onDragStart = { totalY = 0f },
                            onDragEnd = { if (totalY <= -threshold) onSwipeUp() },
                            onDragCancel = { totalY = 0f },
                            onVerticalDrag = { _, dragAmount -> totalY += dragAmount },
                        )
                    },
            ) {
                if (isCurrent) {
                    VideoPlayer(
                        url = ImmichClient.videoPlaybackUrl(serverUrl, asset.id),
                        okHttp = okHttp,
                        paused = videoPaused,
                        muted = videoMuted,
                        onCompleted = onCompleted,
                    )
                }
            }
        }
        AssetType.OTHER -> {
            Box(modifier = Modifier.fillMaxSize().background(Color.Black))
        }
    }
}

/**
 * Owns the ExoPlayer created in [VideoPlayer]'s remember block. Compose can
 * abandon a composition before applying it, in which case DisposableEffect
 * never registers and a prepared player would leak its MediaCodec, threads,
 * and buffers with no release path. RememberObserver guarantees release on
 * every exit path — abandoned, forgotten, or replaced by a new url key.
 */
@androidx.annotation.OptIn(UnstableApi::class)
private class PlayerHolder(val player: ExoPlayer) : RememberObserver {
    override fun onRemembered() {}
    override fun onForgotten() = player.release()
    override fun onAbandoned() = player.release()
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun VideoPlayer(
    url: String,
    okHttp: okhttp3.OkHttpClient,
    paused: Boolean,
    muted: Boolean,
    onCompleted: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val player = remember(url) {
        // Cache-backed source: serves the prefetched head from disk and caches
        // the rest, so album re-loops replay without re-buffering. Shares the
        // one process-wide SimpleCache with the prefetch path.
        val dataSourceFactory = CacheDataSource.Factory()
            .setCache(VideoCache.get(context))
            .setUpstreamDataSourceFactory(OkHttpDataSource.Factory(okHttp))
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        // Larger min buffer rides out the frame's Wi-Fi jitter; the byte cap
        // keeps buffered memory bounded on the 512 MB device even for the
        // high-bitrate H.264 originals.
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 30_000,
                /* maxBufferMs = */ 60_000,
                /* bufferForPlaybackMs = */ 2_000,
                /* bufferForPlaybackAfterRebufferMs = */ 5_000,
            )
            .setTargetBufferBytes(videoBufferBytes(Runtime.getRuntime().maxMemory()))
            .build()
        PlayerHolder(
            ExoPlayer.Builder(context)
                .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
                .setLoadControl(loadControl)
                .build()
                .apply {
                    setAudioAttributes(audioAttributes, true)
                    setMediaItem(MediaItem.fromUri(url))
                    volume = 0f
                    prepare()
                    playWhenReady = true
                },
        )
    }.player

    var buffering by remember(url) { mutableStateOf(true) }
    var hasStartedPlaying by remember(url) { mutableStateOf(false) }
    var advanceRequested by remember(url) { mutableStateOf(false) }

    LaunchedEffect(url) {
        // Give a slow-starting video longer to buffer before giving up and
        // skipping it — prefetch usually beats this, but a cold high-bitrate
        // original on weak Wi-Fi can legitimately need more than 20 s.
        delay(30_000)
        if (!hasStartedPlaying) advanceRequested = true
    }

    LaunchedEffect(url, advanceRequested) {
        if (advanceRequested) {
            // give MediaCodec / MediaServer a beat to clean up before the next ExoPlayer instance is built
            delay(1_000)
            // A drag can cancel the scroll to the next page, so keep asking. This
            // player leaves the composition, and ends the loop, when the page changes.
            while (true) {
                onCompleted()
                delay(SlideshowDefaults.VIDEO_ADVANCE_RETRY_MS)
            }
        }
    }

    val currentPaused by rememberUpdatedState(paused)
    DisposableEffect(lifecycleOwner, player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING || state == Player.STATE_IDLE
                if (state == Player.STATE_READY) hasStartedPlaying = true
                if (state == Player.STATE_ENDED) advanceRequested = true
            }

            override fun onPlayerError(error: PlaybackException) {
                buffering = false
                advanceRequested = true
            }
        }
        player.addListener(listener)
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> player.pause()
                // Resume where ON_STOP paused, unless the user had paused the video.
                Lifecycle.Event.ON_START -> player.playWhenReady = !currentPaused
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            player.removeListener(listener)
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(paused, player) {
        player.playWhenReady = !paused
    }

    LaunchedEffect(muted, player) {
        player.volume = if (muted) 0f else 1f
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                    resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                    setBackgroundColor(android.graphics.Color.BLACK)
                }
            },
            update = { view -> view.player = player },
        )
        if (buffering) {
            SpinnerOverlay()
        }
    }
}

private fun backgroundBlur(context: Context) = BlurTransformation(
    context,
    radius = SlideshowDefaults.BLUR_RADIUS,
    sampling = SlideshowDefaults.BLUR_SAMPLING,
)

@Composable
private fun ControlsOverlay(
    albumName: String,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
) {
    val solid = Color(0xFF000000)
    Box(modifier = Modifier.fillMaxSize()) {
        // Top: album name centered
        if (albumName.isNotBlank()) {
            Text(
                text = albumName,
                color = Color.White,
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 32.dp)
                    .background(Color(0x66000000), RoundedCornerShape(12.dp))
                    .padding(horizontal = 24.dp, vertical = 12.dp),
            )
        }

        // Middle-left: Previous
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 24.dp)
                .size(120.dp)
                .background(solid, CircleShape)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = true).consume()
                        val up = waitForUpOrCancellation()
                        if (up != null) {
                            up.consume()
                            onPrevious()
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.SkipPrevious,
                contentDescription = stringResource(R.string.common_previous),
                tint = Color.White,
                modifier = Modifier.size(72.dp),
            )
        }


        // Middle-right: Next
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 24.dp)
                .size(120.dp)
                .background(solid, CircleShape)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = true).consume()
                        val up = waitForUpOrCancellation()
                        if (up != null) {
                            up.consume()
                            onNext()
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.SkipNext,
                contentDescription = stringResource(R.string.common_next),
                tint = Color.White,
                modifier = Modifier.size(72.dp),
            )
        }
    }
}

@Composable
private fun ErrorState(message: String, onExit: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.slideshow_failed_to_load), color = Color.White, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(message, color = Color(0xFFFF8888), style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(16.dp))
        IconButton(onClick = onExit) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back), tint = Color.White)
        }
    }
}

@Composable
private fun EmptyState(onExit: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.slideshow_empty), color = Color.White)
        Spacer(Modifier.height(16.dp))
        IconButton(onClick = onExit) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back), tint = Color.White)
        }
    }
}

// Overlays moved to com.immichframe.app.ui.slideshow.* — re-exported below for backward compatibility.
@Composable private fun DateTimeOverlay(modifier: Modifier = Modifier) =
    com.immichframe.app.ui.slideshow.DateTimeOverlay(modifier)

@Composable private fun WeatherOverlay(latitude: Double, longitude: Double, modifier: Modifier = Modifier) =
    com.immichframe.app.ui.slideshow.WeatherOverlay(latitude, longitude, modifier)

@Composable private fun HintOverlay(modifier: Modifier = Modifier) =
    com.immichframe.app.ui.slideshow.HintOverlay(modifier)

@Composable private fun AssetMetaOverlay(asset: AssetDto, modifier: Modifier = Modifier) =
    com.immichframe.app.ui.slideshow.AssetMetaOverlay(asset, modifier)

@Composable private fun SpinnerOverlay() =
    com.immichframe.app.ui.slideshow.SpinnerOverlay()

