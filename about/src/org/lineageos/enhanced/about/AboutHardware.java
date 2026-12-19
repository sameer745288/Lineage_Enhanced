/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.about;

import android.app.ActivityManager;
import android.content.Context;
import android.icu.text.MeasureFormat;
import android.icu.text.NumberFormat;
import android.icu.util.Measure;
import android.icu.util.MeasureUnit;
import android.os.Build;

import java.util.Locale;

/** Hardware values as the running system reports them. */
final class AboutHardware {

    private AboutHardware() {}

    static String processor(Context context) {
        return AboutInfo.processorName(Build.SOC_MODEL, Build.HARDWARE,
                context.getResources().getStringArray(R.array.config_about_soc_names));
    }

    /** Installed RAM, not the smaller amount that the kernel leaves to Android. */
    static String memory(Context context) {
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        context.getSystemService(ActivityManager.class).getMemoryInfo(info);
        long bytes = info.advertisedMem > 0 ? info.advertisedMem : info.totalMem;
        // Formatter always adds a decimal below 10 GB.
        Locale locale = context.getResources().getConfiguration().getLocales().get(0);
        NumberFormat number = NumberFormat.getInstance(locale);
        number.setMaximumFractionDigits(1);
        return MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.SHORT, number)
                .format(new Measure(bytes / 1e9, MeasureUnit.GIGABYTE));
    }
}
