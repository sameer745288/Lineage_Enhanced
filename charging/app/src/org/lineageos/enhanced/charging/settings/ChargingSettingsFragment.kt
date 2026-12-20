/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.charging.settings

import android.os.Bundle
import android.provider.Settings
import androidx.preference.TwoStatePreference
import com.android.settingslib.widget.ButtonPreference
import com.android.settingslib.widget.SettingsBasePreferenceFragment
import com.android.settingslib.widget.SliderPreference
import org.lineageos.enhanced.charging.ChargingOptions

/** Stores every change at once. SystemUI reads it when the next charger is connected. */
class ChargingSettingsFragment : SettingsBasePreferenceFragment() {

    private lateinit var preview: ChargingPreviewPreference

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.charging_settings, rootKey)
        val context = requireContext()
        val options = ChargingOptions.read(context.contentResolver, context.userId)

        preview = findPreference("preview")!!
        findPreference<ButtonPreference>("play")!!.setOnClickListener { preview.play() }

        bindSwitch(ChargingOptions.ENABLED, options.enabled)
        bindSwitch(ChargingOptions.DYNAMIC_COLOR, options.dynamicColor)

        val duration = findPreference<SliderPreference>(ChargingOptions.SECONDS)!!
        duration.setSliderIncrement(1)
        duration.setTickVisible(true)
        duration.value = options.seconds
        duration.summary = describe(options.seconds)
        duration.setOnPreferenceChangeListener { preference, value ->
            store(ChargingOptions.SECONDS, value as Int)
            preference.summary = describe(value)
            true
        }
    }

    override fun onStop() {
        preview.rest()
        super.onStop()
    }

    private fun bindSwitch(key: String, checked: Boolean) {
        val switch = findPreference<TwoStatePreference>(key)!!
        switch.isChecked = checked
        switch.setOnPreferenceChangeListener { _, value ->
            store(key, if (value as Boolean) 1 else 0)
            preview.update()
            true
        }
    }

    private fun store(key: String, value: Int) {
        Settings.Secure.putInt(requireContext().contentResolver, key, value)
    }

    private fun describe(seconds: Int): String =
        resources.getQuantityString(R.plurals.charging_animation_duration_summary, seconds, seconds)
}
