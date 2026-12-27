package com.immichframe.app

/** Magic numbers that influence the slideshow behaviour, gathered in one place. */
object SlideshowDefaults {

    /** Auto-advance interval for image pages. */
    const val SLIDE_INTERVAL_MS: Long = 30_000L

    /** Controls overlay auto-hide. Restart timer on each user interaction. */
    const val CONTROLS_TIMEOUT_MS: Long = 5_000L

    /** Swipe-up hint visibility once per controls reveal. */
    const val HINT_TIMEOUT_MS: Long = 3_000L

    /** Crossfade duration during 30s auto-advance. */
    const val CROSSFADE_DURATION_MS: Int = 800

    /**
     * Pager virtual count gives the carousel its "infinite" feel. Starting
     * halfway at 30 s per slide, this lasts for decades.
     */
    const val PAGER_VIRTUAL_COUNT: Int = 100_000_000

    /** How often a finished video asks for the next slide until the page has changed. */
    const val VIDEO_ADVANCE_RETRY_MS: Long = 3_000L

    /** Upper limit of the video buffer, for devices with enough memory. */
    const val VIDEO_BUFFER_MAX_BYTES: Int = 32 * 1024 * 1024

    /** How long a photo that failed to load waits before it is tried again. */
    const val IMAGE_RETRY_MS: Long = 5_000L

    /** Weather polling interval — matches Open-Meteo's update cadence. */
    const val WEATHER_REFRESH_MS: Long = 15L * 60_000L

    /** Weather retry interval as long as there is no value yet. */
    const val WEATHER_RETRY_MS: Long = 60_000L

    /** How often the playing album is reloaded to pick up new and removed photos. */
    const val ALBUM_REFRESH_MS: Long = 6L * 60L * 60_000L

    /** Slop the user needs to drag up before the slideshow exits to album picker. */
    const val SWIPE_UP_EXIT_THRESHOLD_DP: Int = 120

    /** Mute hit area in the bottom-right corner. */
    const val MUTE_HIT_SIZE_DP: Int = 240
    const val MUTE_HIT_INSET_DP: Int = 10

    /**
     * Blur transformation parameters for the no-bars fill behind landscape/portrait
     * shots. The sampling fits the small Immich thumbnail (about 250 px), which
     * replaces the large preview as the source.
     */
    const val BLUR_RADIUS: Float = 25f
    const val BLUR_SAMPLING: Float = 1.5f
}

/**
 * The player buffers on the app heap, next to several full screen photos. Some
 * devices give an app only 48 MB, so the buffer may use at most a quarter of it.
 */
fun videoBufferBytes(maxHeapBytes: Long): Int =
    (maxHeapBytes / 4).coerceAtMost(SlideshowDefaults.VIDEO_BUFFER_MAX_BYTES.toLong()).toInt()

/** Maps a virtual pager page to an asset index, wrapping in both directions. */
fun assetIndexFor(page: Int, startPage: Int, count: Int): Int =
    if (count == 0) 0 else (page - startPage).mod(count)
