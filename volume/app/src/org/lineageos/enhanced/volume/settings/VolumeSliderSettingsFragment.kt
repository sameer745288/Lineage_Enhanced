/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.volume.settings

import android.os.Bundle
import android.provider.Settings
import androidx.preference.ListPreference
import com.android.settingslib.widget.SettingsBasePreferenceFragment
import org.lineageos.enhanced.volume.VolumeSliderOptions

/** Stores every change at once. Quick Settings follows it immediately. */
class VolumeSliderSettingsFragment : SettingsBasePreferenceFragment() {

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.volume_slider_settings, rootKey)
        val resolver = requireContext().contentResolver
        for ((key, default) in VolumeSliderOptions.DEFAULTS) {
            val list = findPreference<ListPreference>(key)!!
            list.value = Settings.Secure.getInt(resolver, key, default).toString()
            list.setOnPreferenceChangeListener { _, value ->
                if (key == VolumeSliderOptions.SHOW) updatePosition(value as String)
                Settings.Secure.putInt(resolver, key, (value as String).toInt())
            }
        }
        updatePosition(findPreference<ListPreference>(VolumeSliderOptions.SHOW)!!.value)
    }

    private fun updatePosition(show: String) {
        findPreference<ListPreference>(VolumeSliderOptions.POSITION)!!.isEnabled =
            show.toInt() != VolumeSliderOptions.SHOW_NEVER
    }
}
