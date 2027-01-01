/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.livebar

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/**
 * Makes one pill out of that of the always-on display and that of the lock screen. On the way from
 * one to the other, only [LiveBar] is there and changes its look.
 */
@Stable
class LiveBarWaking
internal constructor(
    private val aod: State<Float>,
    private val lockScreen: State<Float>,
    private val shortcuts: State<Float>,
) {
    internal val isBetween by derivedStateOf { aod.value > 0f && lockScreen.value > 0f }
    internal var isOnePill by mutableStateOf(false)

    // Where the look was when the phone began to wake up or to go to sleep, which can be half way.
    private var start = 0f
    private var startLook = 0f
    private var end = 1f

    internal fun turn(isWaking: Boolean) {
        startLook = if (isBetween) look() else if (isWaking) 0f else 1f
        start = if (isBetween) lockScreen.value else startLook
        end = if (isWaking) 1f else 0f
    }

    private fun look(): Float {
        val part = if (start == end) 1f else (lockScreen.value - start) / (end - start)
        return startLook + (end - startLook) * Standard.transform(part.coerceIn(0f, 1f))
    }

    /** The notification that lights up the always-on display now, if any. */
    var shownAlert: AodAlertPlace? = null

    /** The one whose card becomes the pill. */
    var alert by mutableStateOf<AodAlertPlace?>(null)
        internal set

    val showsLiveBar by derivedStateOf { isOnePill || shortcuts.value > 0f }
    val showsAodLiveBar by derivedStateOf { aod.value > 0f && !isOnePill }

    /** The shortcuts come later than the pill, which has been there before. */
    fun alpha() =
        if (isOnePill) (shortcuts.value + aod.value * 2f).coerceIn(0f, 1f) else shortcuts.value

    fun aodAlpha() = aod.value * (1f - shortcuts.value)

    /** From 0, the look of the always-on display, to 1. */
    fun awake() = if (isOnePill) look() else 1f

    private companion object {
        /** The standard easing of Material. */
        val Standard = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    }
}

/**
 * [aod] and [lockScreen] are how much of both displays is there, together 1 on the way from one to
 * the other. [shortcuts] is the alpha of what else is at the bottom of the lock screen. Without
 * notifications, there is no pill on the always-on display and [hasPill] is false. [isWaking] is
 * whether the lock screen is or comes up.
 */
@Composable
fun rememberLiveBarWaking(
    aod: State<Float>,
    lockScreen: State<Float>,
    shortcuts: State<Float>,
    hasPill: Boolean,
    isWaking: Boolean,
): LiveBarWaking {
    val waking = remember { LiveBarWaking(aod, lockScreen, shortcuts) }
    remember(isWaking) { waking.turn(isWaking) }
    waking.alert = remember(waking.isBetween) { waking.shownAlert.takeIf { waking.isBetween } }
    waking.isOnePill = waking.isBetween && hasPill
    return waking
}
