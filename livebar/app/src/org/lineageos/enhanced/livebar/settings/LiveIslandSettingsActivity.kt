/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.livebar.settings

import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.preference.TwoStatePreference
import com.android.settingslib.collapsingtoolbar.CollapsingToolbarBaseActivity
import com.android.settingslib.collapsingtoolbar.R as ToolbarR
import com.android.settingslib.widget.SettingsBasePreferenceFragment
import org.lineageos.enhanced.livebar.LiveIslandOptions

/** Opened from the Display page in Settings. */
class LiveIslandSettingsActivity : CollapsingToolbarBaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            supportFragmentManager
                .beginTransaction()
                .replace(ToolbarR.id.content_frame, LiveIslandSettingsFragment())
                .commit()
        }
    }
}

/** Stores every change at once. SystemUI follows it immediately. */
class LiveIslandSettingsFragment : SettingsBasePreferenceFragment() {

    /** Null where the switches need all of the height. */
    private var preview: LiveIslandSettingsPreview? = null

    /** The preview stays above the switches while they scroll. */
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val list = super.onCreateView(inflater, container, savedInstanceState)
        if (!PreviewBox.hasRoom(requireContext())) return list
        val preview = LiveIslandSettingsPreview(requireContext()).also { preview = it }
        return PreviewBox.above(list, preview.view)
    }

    override fun onStart() {
        super.onStart()
        preview?.loadWallpaper()
    }

    override fun onDestroyView() {
        preview = null
        super.onDestroyView()
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.live_island_settings, rootKey)
        val resolver = requireContext().contentResolver
        for (key in LiveIslandOptions.KEYS) {
            val switch = findPreference<TwoStatePreference>(key)!!
            // Everything is on until the user turns it off.
            switch.isChecked = Settings.Secure.getInt(resolver, key, 1) != 0
            switch.setOnPreferenceChangeListener { _, value ->
                Settings.Secure.putInt(resolver, key, if (value as Boolean) 1 else 0).also {
                    preview?.update(changed = key)
                }
            }
        }
    }
}
