/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.charging.settings

import android.animation.ValueAnimator
import android.content.Context
import android.os.BatteryManager
import android.util.AttributeSet
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import org.lineageos.enhanced.charging.ChargingOptions
import org.lineageos.enhanced.charging.ChargingTimeline
import org.lineageos.enhanced.charging.SamArtwork
import org.lineageos.enhanced.charging.SamChargingView

/** Shows SAM at rest with the real battery level, and plays on request. No charger is involved. */
class ChargingPreviewPreference(context: Context, attrs: AttributeSet?) :
    Preference(context, attrs) {

    private var view: SamChargingView? = null

    init {
        // Not in XML, where the layout of the expressive theme would win.
        layoutResource = R.layout.charging_preview
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        val bound = holder.findViewById(R.id.charging_preview) as SamChargingView
        if (bound === view && bound.isPlaying) return
        view = bound
        rest()
    }

    fun play() {
        val view = view ?: return
        val options = update()
        val artwork =
            if (ValueAnimator.areAnimatorsEnabled()) SamArtwork.animated(context.resources)
            else SamArtwork.still(context.resources)
        view.play(artwork, ChargingTimeline.fadeStart(options.seconds)) { rest() }
    }

    /** Stops a running preview. */
    fun rest() {
        update()
        view?.show(SamArtwork.still(context.resources))
    }

    /** Applies the level and the ring colour, also while it plays. */
    fun update(): ChargingOptions {
        val options = ChargingOptions.read(context.contentResolver, context.userId)
        val battery = context.getSystemService(BatteryManager::class.java)
        view?.setLevel(battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY))
        view?.setRingColor(options.ringColor(context))
        return options
    }
}
