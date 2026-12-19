/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.about;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.Bundle;

import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceScreen;

import com.android.settings.core.BasePreferenceController;

import java.util.ArrayList;
import java.util.List;

/**
 * Card and page of the device app. Both stay hidden when none of its activities is installed, so
 * other devices need no configuration. Titles, summaries and icons come from the app itself.
 */
public class AboutDeviceController extends BasePreferenceController {

    private static final String META_ICON = "com.android.settings.icon";
    private static final String META_SUMMARY = "com.android.settings.summary";

    private final List<ActivityInfo> mEntries = new ArrayList<>();

    public AboutDeviceController(Context context, String key) {
        super(context, key);
        PackageManager packages = context.getPackageManager();
        for (String name : context.getResources()
                .getStringArray(R.array.config_about_device_entries)) {
            ComponentName component = ComponentName.unflattenFromString(name);
            if (component == null) continue;
            try {
                ActivityInfo info =
                        packages.getActivityInfo(component, PackageManager.GET_META_DATA);
                if (info.exported) mEntries.add(info);
            } catch (PackageManager.NameNotFoundException e) {
                // Not on this device.
            }
        }
    }

    @Override
    public int getAvailabilityStatus() {
        return mEntries.isEmpty() ? UNSUPPORTED_ON_DEVICE : AVAILABLE;
    }

    @Override
    public CharSequence getSummary() {
        PackageManager packages = mContext.getPackageManager();
        return AboutInfo.joinPresent(mEntries.stream()
                .map(info -> info.loadLabel(packages).toString()).toArray(String[]::new));
    }

    @Override
    public void displayPreference(PreferenceScreen screen) {
        super.displayPreference(screen);
        PreferenceCategory category = screen.findPreference("enhanced_device_category");
        if (category == null) return;
        PackageManager packages = mContext.getPackageManager();
        for (int i = 0; i < mEntries.size(); i++) {
            ActivityInfo info = mEntries.get(i);
            Preference entry = new Preference(screen.getContext());
            entry.setKey("enhanced_device_entry_" + i);
            entry.setOrder(i);
            entry.setPersistent(false);
            entry.setTitle(info.loadLabel(packages));
            entry.setSummary(loadSummary(packages, info));
            entry.setIcon(loadIcon(packages, info));
            entry.setIntent(new Intent(Intent.ACTION_MAIN).setComponent(info.getComponentName()));
            category.addPreference(entry);
        }
    }

    private static CharSequence loadSummary(PackageManager packages, ActivityInfo info) {
        Bundle meta = info.metaData;
        int id = meta == null ? 0 : meta.getInt(META_SUMMARY);
        return id == 0 ? null : packages.getText(info.packageName, id, info.applicationInfo);
    }

    private Drawable loadIcon(PackageManager packages, ActivityInfo info) {
        Bundle meta = info.metaData;
        int id = meta == null ? 0 : meta.getInt(META_ICON);
        Drawable icon = id == 0 ? null
                : packages.getDrawable(info.packageName, id, info.applicationInfo);
        if (icon == null) return null;
        icon = icon.mutate();
        icon.setTint(mContext.getColor(R.color.about_icon));
        return icon;
    }
}
