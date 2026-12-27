package com.immichframe.app.ui.slideshow

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Tracks the controls overlay + swipe-up hint timers.
 *
 *  - showControls extends on each user interaction (tap / next / prev).
 *  - showHint only fires once per controls reveal and never extends.
 */
@Stable
class ControlsState {
    var showControls by mutableStateOf(false)
        private set
    var showHint by mutableStateOf(false)
        private set

    /** Bumped on every user interaction to reset the controls auto-hide timer. */
    var interactionNonce by mutableStateOf(0)
        private set

    /** Called when the user taps anywhere outside the mute hit area. */
    fun onUserTap() {
        if (!showControls) showHint = true
        showControls = true
        interactionNonce++
    }

    /** Called by next/prev button — extends controls visibility but not the hint. */
    fun onUserNavigated() {
        interactionNonce++
    }

    fun hideControls() {
        showControls = false
    }

    fun hideHint() {
        showHint = false
    }
}
