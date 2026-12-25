/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.livebar.settings

import android.content.Context
import android.os.SystemClock
import android.text.format.DateFormat
import com.android.internal.R as InternalR
import java.util.Calendar
import org.lineageos.enhanced.livebar.ChargingCard
import org.lineageos.enhanced.livebar.ControlCard
import org.lineageos.enhanced.livebar.ExampleNotifications
import org.lineageos.enhanced.livebar.LiveBarCard
import org.lineageos.enhanced.livebar.LiveBarOptions
import org.lineageos.enhanced.livebar.LiveCard
import org.lineageos.enhanced.livebar.LiveTimer
import org.lineageos.enhanced.livebar.MusicCard
import org.lineageos.enhanced.livebar.R as BarR

/** One card for every switch of the page. */
class LiveBarExampleCards(private val context: Context) {

    private val notifications = ExampleNotifications(context)

    private val music =
        MusicCard(
            key = "music",
            appName = null,
            appIcon = null,
            title = context.getString(R.string.live_bar_example_song),
            artist = context.getString(R.string.live_bar_example_artist),
            artwork = null,
            colors = null,
            playing = true,
            position = null,
            onPlayPause = {},
            onPrevious = {},
            onNext = {},
            onSeek = null,
            startAction = null,
            endAction = null,
            outputName = null,
            onOutput = null,
            onOpen = null,
        )

    private val call =
        LiveCard(
            key = "live",
            appName = null,
            appIcon = null,
            icon = context.getDrawable(BarR.drawable.livebar_call),
            title = context.getString(R.string.live_bar_example_call),
            text = "",
            timer = LiveTimer(SystemClock.elapsedRealtime() - CALL_MS, countDown = false),
            progress = null,
            isCall = true,
            onOpen = null,
        )

    private val charging =
        ChargingCard(LEVEL, context.getString(R.string.live_bar_example_time_left))

    private val torch =
        control(
            ControlCard.Kind.Torch,
            InternalR.drawable.ic_qs_flashlight,
            R.string.live_bar_torch_title,
            R.string.live_bar_example_on,
        )

    private val alarm =
        control(
                ControlCard.Kind.Alarm,
                InternalR.drawable.ic_audio_alarm,
                R.string.live_bar_alarm_title,
                R.string.live_bar_example_tomorrow,
            )
            .copy(time = DateFormat.getTimeFormat(context).format(sevenInTheMorning()))

    private val hotspot =
        control(
            ControlCard.Kind.Hotspot,
            InternalR.drawable.stat_sys_tether_wifi,
            R.string.live_bar_hotspot_title,
            R.string.live_bar_example_devices,
        )

    private val mode =
        control(
            ControlCard.Kind.Mode,
            InternalR.drawable.ic_qs_dnd,
            R.string.live_bar_example_mode,
            R.string.live_bar_example_on,
        )

    private val recording =
        control(
            ControlCard.Kind.Recording,
            BarR.drawable.livebar_record,
            R.string.live_bar_example_recording,
            R.string.live_bar_example_on,
        )

    fun notifications(options: LiveBarOptions) = notifications.card(options.appIcons)

    /** What the bar has with these [options]. */
    fun all(options: LiveBarOptions): List<LiveBarCard> =
        if (!options.enabled) emptyList()
        else LiveBarOptions.KEYS.mapNotNull { key -> forSwitch(key, options) }.distinctBy { it.key }

    /** The card that the switch with this [key] is about, or null while it is off. */
    fun forSwitch(key: String, options: LiveBarOptions): LiveBarCard? =
        when (key) {
            LiveBarOptions.MUSIC -> music.takeIf { options.music }
            LiveBarOptions.LIVE -> call.takeIf { options.live }
            LiveBarOptions.NOTIFICATIONS,
            LiveBarOptions.APP_ICONS -> if (options.notifications) notifications(options) else null
            LiveBarOptions.CHARGING -> charging.takeIf { options.charging }
            LiveBarOptions.TORCH -> torch.takeIf { options.torch }
            LiveBarOptions.ALARM -> alarm.takeIf { options.alarm }
            LiveBarOptions.HOTSPOT -> hotspot.takeIf { options.hotspot }
            LiveBarOptions.MODES -> mode.takeIf { options.modes }
            LiveBarOptions.RECORDING -> recording.takeIf { options.recording }
            else -> null
        }

    private fun control(kind: ControlCard.Kind, icon: Int, title: Int, text: Int) =
        ControlCard(
            kind,
            icon = context.getDrawable(icon),
            title = context.getString(title),
            text = context.getString(text),
        )

    private fun sevenInTheMorning() =
        Calendar.getInstance()
            .apply {
                set(Calendar.HOUR_OF_DAY, 7)
                set(Calendar.MINUTE, 0)
            }
            .time

    private companion object {
        const val LEVEL = 80
        const val CALL_MS = 83_000L
    }
}
