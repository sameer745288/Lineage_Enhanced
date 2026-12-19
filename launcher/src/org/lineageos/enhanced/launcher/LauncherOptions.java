/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.launcher;

import android.content.ContentResolver;
import android.provider.Settings;

/** The options. Launcher3 reads the first three, see the Launcher3 patch in patches/. */
final class LauncherOptions {

    /** Percent of the system density. */
    static final String DENSITY = "enhanced_launcher_density";
    /** 0 follows the grid. */
    static final String DOCK_ICONS = "enhanced_launcher_dock_icons";
    /** 0 follows the grid. */
    static final String DRAWER_COLUMNS = "enhanced_launcher_drawer_columns";
    static final String MOST_USED = "enhanced_launcher_most_used";

    static final int DEFAULT_DENSITY = 100;

    private LauncherOptions() {}

    static int get(ContentResolver resolver, String key, int defaultValue) {
        return Settings.Secure.getInt(resolver, key, defaultValue);
    }

    static void put(ContentResolver resolver, String key, int value) {
        Settings.Secure.putInt(resolver, key, value);
    }

    static boolean isMostUsedEnabled(ContentResolver resolver) {
        return get(resolver, MOST_USED, 1) == 1;
    }
}
