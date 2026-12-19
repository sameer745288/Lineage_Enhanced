/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.launcher;

import android.content.ContentResolver;
import android.os.Bundle;

import androidx.preference.ListPreference;
import androidx.preference.SwitchPreferenceCompat;

import com.android.settingslib.widget.SettingsBasePreferenceFragment;
import com.android.settingslib.widget.SliderPreference;

/** Shows the options and stores every change at once. Launcher3 applies it live. */
public class LauncherOptionsFragment extends SettingsBasePreferenceFragment {

    private static final int DENSITY_STEP = 5;

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.launcher_options, rootKey);
        ContentResolver resolver = requireContext().getContentResolver();

        SliderPreference density = findPreference(LauncherOptions.DENSITY);
        int percent = LauncherOptions.get(
                resolver, LauncherOptions.DENSITY, LauncherOptions.DEFAULT_DENSITY);
        density.setSliderIncrement(DENSITY_STEP);
        density.setTickVisible(true);
        density.setUpdatesContinuously(false);
        density.setValue(percent);
        density.setSummary(describeDensity(percent));
        density.setOnPreferenceChangeListener((preference, value) -> {
            LauncherOptions.put(resolver, LauncherOptions.DENSITY, (Integer) value);
            preference.setSummary(describeDensity((Integer) value));
            return true;
        });

        ListPreference dock = bindCount(resolver, LauncherOptions.DOCK_ICONS);
        dock.setSummaryProvider(preference ->
                dock.getEntry() + "\n" + getString(R.string.dock_icons_note));
        bindCount(resolver, LauncherOptions.DRAWER_COLUMNS);

        SwitchPreferenceCompat mostUsed = findPreference(LauncherOptions.MOST_USED);
        mostUsed.setChecked(LauncherOptions.isMostUsedEnabled(resolver));
        mostUsed.setOnPreferenceChangeListener((preference, value) -> {
            LauncherOptions.put(resolver, LauncherOptions.MOST_USED, (Boolean) value ? 1 : 0);
            return true;
        });
    }

    private ListPreference bindCount(ContentResolver resolver, String key) {
        ListPreference list = findPreference(key);
        list.setValue(String.valueOf(LauncherOptions.get(resolver, key, 0)));
        list.setOnPreferenceChangeListener((preference, value) -> {
            LauncherOptions.put(resolver, key, Integer.parseInt((String) value));
            return true;
        });
        return list;
    }

    private String describeDensity(int percent) {
        int systemDpi = getResources().getConfiguration().densityDpi;
        return getString(R.string.density_summary, systemDpi * percent / 100, percent);
    }
}
