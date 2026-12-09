package com.nendo.argosy.util

import android.app.Activity
import android.view.Display
import androidx.core.content.ContextCompat
import com.nendo.argosy.data.preferences.LauncherFrameRate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * The rate to vote for: the fastest mode this display offers, or null to leave the vote off and let
 * the display keep its default.
 *
 * The rate is read off the display rather than hardcoded, because the panels differ per device and
 * a vote for a rate a panel does not have is ignored.
 */
fun Activity.frameRateVote(mode: LauncherFrameRate): Float? {
    if (mode == LauncherFrameRate.DEVICE_DEFAULT) return null
    val display = ContextCompat.getDisplayOrDefault(this) ?: return null
    return display.supportedModes
        .maxOfOrNull { it.refreshRate }
        ?.takeIf { it > 0f }
}

/**
 * Applies [mode] to this window and keeps it applied as the setting changes.
 *
 * A vote, not a mode pin: `setFrameRate` is what SurfaceFlinger schedules against, and it lets the
 * panel fall back when nothing is moving. It has to be reapplied on resume because a window that
 * was stopped comes back with the vote cleared.
 */
fun Activity.followLauncherFrameRate(
    scope: CoroutineScope,
    rates: Flow<LauncherFrameRate>,
    onMode: (LauncherFrameRate) -> Unit = {}
) {
    scope.launch {
        rates
            .distinctUntilChanged()
            .collect { mode ->
                onMode(mode)
                applyFrameRateVote(mode)
            }
    }
}

/** Puts the current vote back, for a window that is resuming. */
fun Activity.reapplyFrameRateVote(mode: LauncherFrameRate) {
    applyFrameRateVote(mode)
}

private fun Activity.applyFrameRateVote(mode: LauncherFrameRate) {
    // preferredRefreshRate is the app's request for a render rate. It is what the system puts in the
    // display's appRequest range, so it is a ceiling the scheduler may still fall below when nothing
    // is moving, rather than a pinned mode. 0 means no preference.
    window.attributes = window.attributes.apply { preferredRefreshRate = frameRateVote(mode) ?: 0f }
}

/** The display's fastest rate, or null when the platform cannot say. Used for logging and tests. */
fun Display.highestRefreshRate(): Float? = supportedModes.maxOfOrNull { it.refreshRate }
