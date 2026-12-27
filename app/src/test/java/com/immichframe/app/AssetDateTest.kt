package com.immichframe.app

import com.immichframe.app.ui.slideshow.formatAssetDate
import com.immichframe.app.ui.slideshow.withRfc822Offset
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.util.TimeZone

class AssetDateTest {

    private val original = TimeZone.getDefault()

    @Before
    fun setAmsterdam() = TimeZone.setDefault(TimeZone.getTimeZone("Europe/Amsterdam"))

    @After
    fun restore() = TimeZone.setDefault(original)

    private fun asset(local: String? = null, created: String? = null, exif: String? = null) = AssetDto(
        id = "a",
        type = "IMAGE",
        fileCreatedAt = created,
        localDateTime = local,
        exifInfo = ExifInfoDto(dateTimeOriginal = exif),
    )

    @Test
    fun `late evening photo keeps its own day`() {
        assertEquals("1 juli 2026", formatAssetDate(asset(local = "2026-07-01T23:30:00.000Z")))
    }

    @Test
    fun `local time wins over the exif instant`() {
        val photo = asset(local = "2026-07-01T23:30:00.000Z", exif = "2026-07-02T03:30:00.000+00:00")
        assertEquals("1 juli 2026", formatAssetDate(photo))
    }

    @Test
    fun `local time without a zone suffix keeps its day`() {
        assertEquals("1 juli 2026", formatAssetDate(asset(local = "2026-07-01T23:30:00")))
        assertEquals("1 juli 2026", formatAssetDate(asset(local = "2026-07-01T00:30:00")))
    }

    @Test
    fun `real instants are shown in the device time zone`() {
        assertEquals("2 juli 2026", formatAssetDate(asset(exif = "2026-07-01T23:30:00.000Z")))
        assertEquals("2 juli 2026", formatAssetDate(asset(created = "2026-07-01T23:30:00.000Z")))
    }

    @Test
    fun `offsets are respected with and without milliseconds`() {
        assertEquals("2 juli 2026", formatAssetDate(asset(exif = "2026-07-01T23:30:00Z")))
        assertEquals("2 juli 2026", formatAssetDate(asset(exif = "2026-07-01T23:30:00+00:00")))
        assertEquals("1 juli 2026", formatAssetDate(asset(exif = "2026-07-02T03:30:00.000+09:00")))
        assertEquals("2 juli 2026", formatAssetDate(asset(exif = "2026-07-01T18:30:00.000-0400")))
    }

    // The X pattern letter does not exist on API 23, which these JVM tests cannot show.
    @Test
    fun `offsets are rewritten for the API 23 date parser`() {
        assertEquals("2026-07-01T23:30:00.000+0000", withRfc822Offset("2026-07-01T23:30:00.000Z"))
        assertEquals("2026-07-01T23:30:00+0200", withRfc822Offset("2026-07-01T23:30:00+02:00"))
        assertEquals("2026-07-01T23:30:00-0430", withRfc822Offset("2026-07-01T23:30:00-0430"))
        assertEquals("2026-07-01T23:30:00", withRfc822Offset("2026-07-01T23:30:00"))
        assertEquals("2026-07-01", withRfc822Offset("2026-07-01"))
    }

    @Test
    fun `missing or unreadable dates give nothing`() {
        assertEquals("", formatAssetDate(asset()))
        assertEquals("", formatAssetDate(asset(local = "geen datum")))
    }
}
