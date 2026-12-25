/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.livebar.settings

import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.CrossWindowBlurListeners
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.preference.TwoStatePreference
import com.android.settingslib.widget.SettingsBasePreferenceFragment
import java.util.function.Consumer
import org.lineageos.enhanced.livebar.LiveBarOptions

/**
 * Stores every change at once. SystemUI follows it immediately. The one for the blur is the switch
 * of the whole system, which Settings shows as "Reduce blur effects" under Accessibility.
 */
class LiveBarSettingsFragment : SettingsBasePreferenceFragment() {

    private lateinit var blur: TwoStatePreference
    /** Null where the switches need all of the height. */
    private var preview: LiveBarSettingsPreview? = null
    /** Also called for changes from elsewhere and by Battery Saver. */
    private val blurListener =
        Consumer<Boolean> { blurs ->
            updateBlur()
            preview?.setBlurs(blurs)
        }

    /** The preview stays above the switches while they scroll. */
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val list = super.onCreateView(inflater, container, savedInstanceState)
        if (!PreviewBox.hasRoom(requireContext())) return list
        val preview = LiveBarSettingsPreview(requireContext()).also { preview = it }
        return PreviewBox.above(list, preview.view)
    }

    override fun onDestroyView() {
        preview = null
        super.onDestroyView()
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.live_bar_settings, rootKey)
        val resolver = requireContext().contentResolver
        for (key in LiveBarOptions.KEYS) {
            val switch = findPreference<TwoStatePreference>(key)!!
            // Everything is on until the user turns it off.
            switch.isChecked = Settings.Secure.getInt(resolver, key, 1) != 0
            switch.setOnPreferenceChangeListener { _, value ->
                Settings.Secure.putInt(resolver, key, if (value as Boolean) 1 else 0).also {
                    preview?.update(changed = key)
                }
            }
        }
        blur = findPreference(KEY_BLUR)!!
        blur.isVisible = CrossWindowBlurListeners.CROSS_WINDOW_BLUR_SUPPORTED
        blur.setOnPreferenceChangeListener { _, value ->
            Settings.Global.putInt(
                resolver,
                Settings.Global.DISABLE_WINDOW_BLURS,
                if (value as Boolean) 0 else 1,
            )
        }
    }

    override fun onStart() {
        super.onStart()
        preview?.loadWallpaper()
        updateBlur()
        requireActivity()
            .windowManager
            .addCrossWindowBlurEnabledListener(requireContext().mainExecutor, blurListener)
    }

    override fun onStop() {
        requireActivity().windowManager.removeCrossWindowBlurEnabledListener(blurListener)
        super.onStop()
    }

    private fun updateBlur() {
        val context = context ?: return
        val saving = context.getSystemService(PowerManager::class.java)!!.isPowerSaveMode
        blur.isEnabled = !saving
        blur.isChecked =
            Settings.Global.getInt(context.contentResolver, Settings.Global.DISABLE_WINDOW_BLURS, 0) == 0
        blur.setSummary(
            if (saving) R.string.live_bar_blur_battery_saver else R.string.live_bar_blur_summary
        )
    }

    private companion object {
        const val KEY_BLUR = "system_blur"
    }
}
