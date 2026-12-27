package com.immichframe.app

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WeatherUpdatesTest {

    @Test
    fun `retries every minute until the first value and then every 15 minutes`() = runTest {
        val sunny = WeatherSnapshot(tempCelsius = 20.0, weatherCode = 0)
        val cloudy = WeatherSnapshot(tempCelsius = 15.0, weatherCode = 3)
        val answers = ArrayDeque(listOf(null, null, sunny, null, cloudy))
        val callMinutes = mutableListOf<Long>()

        val values = weatherUpdates {
            callMinutes += currentTime / 60_000
            answers.removeFirst()
        }.take(2).toList()

        assertEquals(listOf(sunny, cloudy), values)
        assertEquals(listOf(0L, 1L, 2L, 17L, 32L), callMinutes)
    }
}
