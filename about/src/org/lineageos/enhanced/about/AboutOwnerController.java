/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.about;

import android.content.Context;
import android.content.Intent;
import android.os.UserManager;
import android.provider.Settings;

import androidx.preference.Preference;
import androidx.preference.PreferenceScreen;

import com.android.settings.core.BasePreferenceController;

/** The user name of the stock header. Opens the user settings where the device has them. */
public class AboutOwnerController extends BasePreferenceController {

    public AboutOwnerController(Context context, String key) {
        super(context, key);
    }

    @Override
    public int getAvailabilityStatus() {
        return AVAILABLE;
    }

    @Override
    public CharSequence getSummary() {
        return mContext.getSystemService(UserManager.class).getUserName();
    }

    @Override
    public void displayPreference(PreferenceScreen screen) {
        super.displayPreference(screen);
        Preference preference = screen.findPreference(getPreferenceKey());
        if (preference == null) return;
        if (UserManager.supportsMultipleUsers()) {
            preference.setIntent(new Intent(Settings.ACTION_USER_SETTINGS)
                    .setPackage(mContext.getPackageName()));
        } else {
            preference.setSelectable(false);
            preference.setWidgetLayoutResource(0);
        }
    }
}
