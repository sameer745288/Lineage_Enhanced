/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.livebar

import android.content.Context
import android.os.SystemClock
import com.android.internal.R as InternalR

/** One card for every switch, for the previews. Nothing private belongs there. */
class LiveIslandExamples(private val context: Context) {

    private val now = SystemClock.elapsedRealtime()

    private val music =
        MusicCard(
            key = "music",
            appName = null,
            appIcon = null,
            title = "",
            artist = "",
            artwork = null,
            colors = null,
            playing = true,
            position = null,
            onPlayPause = null,
            onPrevious = null,
            onNext = null,
            onSeek = null,
            startAction = null,
            endAction = null,
            outputName = null,
            onOutput = null,
            onOpen = null,
        )

    private val call = live("call", R.drawable.livebar_call, LiveTimer(now - CALL_MS, false), true)

    private val timer = live("live", R.drawable.livebar_timer, LiveTimer(now + TIMER_MS, true), false)

    private val charging = ChargingCard(LEVEL, timeLeft = null)

    private val torch =
        control(
            ControlCard.Kind.Torch,
            InternalR.drawable.ic_qs_flashlight,
            context.getString(R.string.livebar_percent, TORCH_LEVEL),
        )

    private val hotspot =
        control(ControlCard.Kind.Hotspot, InternalR.drawable.stat_sys_tether_wifi, "2")

    private val recording = control(ControlCard.Kind.Recording, R.drawable.livebar_record, "")

    /** What the island has with these [options], the most important one first. */
    fun all(options: LiveIslandOptions): List<LiveBarCard> =
        if (!options.enabled) emptyList()
        else LiveIslandOptions.KEYS.mapNotNull { forSwitch(it, options) }.sortedBy { it.order }

    /** The card that the switch with this [key] is about, or null while it is off. */
    fun forSwitch(key: String, options: LiveIslandOptions): LiveBarCard? =
        when (key) {
            LiveIslandOptions.MUSIC -> music.takeIf { options.music }
            LiveIslandOptions.CALLS -> call.takeIf { options.calls }
            LiveIslandOptions.LIVE -> timer.takeIf { options.live }
            LiveIslandOptions.CHARGING -> charging.takeIf { options.charging }
            LiveIslandOptions.TORCH -> torch.takeIf { options.torch }
            LiveIslandOptions.HOTSPOT -> hotspot.takeIf { options.hotspot }
            LiveIslandOptions.RECORDING -> recording.takeIf { options.recording }
            else -> null
        }

    private fun live(key: String, icon: Int, timer: LiveTimer, isCall: Boolean) =
        LiveCard(
            key = key,
            appName = null,
            appIcon = null,
            icon = context.getDrawable(icon),
            title = "",
            text = "",
            timer = timer,
            progress = null,
            isCall = isCall,
            onOpen = null,
        )

    private fun control(kind: ControlCard.Kind, icon: Int, text: String) =
        ControlCard(kind, icon = context.getDrawable(icon), title = "", text = text)

    private companion object {
        const val CALL_MS = 83_000L
        const val TIMER_MS = 8 * 60_000L
        const val LEVEL = 80
        const val TORCH_LEVEL = 75
    }
}
