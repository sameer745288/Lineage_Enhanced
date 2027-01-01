/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.about;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.database.ContentObserver;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.UserManager;
import android.os.storage.StorageManager;
import android.provider.Settings;
import android.text.TextUtils;
import android.text.format.DateFormat;

import androidx.preference.Preference;
import androidx.preference.PreferenceScreen;

import com.android.settings.SettingsActivity;
import com.android.settings.Utils;
import com.android.settings.core.BasePreferenceController;
import com.android.settings.deviceinfo.HardwareInfoPreferenceController;
import com.android.settingslib.core.lifecycle.LifecycleObserver;
import com.android.settingslib.core.lifecycle.events.OnCreate;
import com.android.settingslib.core.lifecycle.events.OnStart;
import com.android.settingslib.core.lifecycle.events.OnStop;
import com.android.settingslib.deviceinfo.PrivateStorageInfo;
import com.android.settingslib.deviceinfo.StorageManagerVolumeProvider;
import com.android.settingslib.metadata.PreferenceSearchIndexablesProvider;
import com.android.settingslib.utils.ThreadUtils;

import java.util.Locale;

/** Fills the dashboard and keeps the detail categories off the home page. */
public class AboutHomeController extends BasePreferenceController
        implements LifecycleObserver, OnCreate, OnStart, OnStop {

    private final ContentObserver mNameObserver =
            new ContentObserver(new Handler(Looper.getMainLooper())) {
                @Override
                public void onChange(boolean selfChange) {
                    mState.deviceName = deviceName();
                    mDashboard.setState(mState);
                }
            };
    private final AboutDashboardPreference.State mState = new AboutDashboardPreference.State();
    private PreferenceScreen mScreen;
    private AboutDashboardPreference mDashboard;
    private boolean mHome = true;

    public AboutHomeController(Context context, String key) {
        super(context, key);
    }

    /** Detail pages share this screen and its controllers, but not the dashboard. */
    void setDetailPage() {
        mHome = false;
    }

    @Override
    public int getAvailabilityStatus() {
        return AVAILABLE;
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        if (!mHome || savedInstanceState != null || !(mContext instanceof Activity activity)) {
            return;
        }
        // Search and deep links open this page with the key of a row that moved to a detail page.
        String key = requestedKey(activity.getIntent());
        AboutSection section = AboutSection.forPreference(key);
        if (section != null) AboutSectionFragment.open(mContext, section, key);
    }

    private static String requestedKey(Intent intent) {
        if (intent == null) return null;
        String key = intent.getStringExtra(SettingsActivity.EXTRA_FRAGMENT_ARG_KEY);
        Bundle args = intent.getBundleExtra(SettingsActivity.EXTRA_SHOW_FRAGMENT_ARGUMENTS);
        if (key == null && args != null) {
            key = args.getString(SettingsActivity.EXTRA_FRAGMENT_ARG_KEY);
        }
        return PreferenceSearchIndexablesProvider.Companion.getHighlightKey(key);
    }

    @Override
    public void displayPreference(PreferenceScreen screen) {
        super.displayPreference(screen);
        mScreen = screen;
        mDashboard = screen.findPreference(getPreferenceKey());
        for (AboutSection section : AboutSection.values()) {
            for (String category : section.categories) hide(screen, category);
        }
        hide(screen, "enhanced_hidden_category");
        if (mHome) hide(screen, "enhanced_credits");
        if (!hasPhone()) hide(screen, "enhanced_open_sim");
        if (!mHome) return;

        mState.deviceName = deviceName();
        mState.model = HardwareInfoPreferenceController.getDeviceModel();
        mState.processor = AboutHardware.processor(mContext);
        mState.memory = AboutHardware.memory(mContext);
        mState.androidVersion = Build.VERSION.RELEASE_OR_PREVIEW_DISPLAY;
        mState.securityPatch = AboutInfo.patchMonth(Build.VERSION.SECURITY_PATCH,
                DateFormat.getBestDateTimePattern(Locale.getDefault(), "MMMMyyyy"),
                Locale.getDefault());
        // The stock preferences stay on the screen, so their own dialogs and rules apply.
        mState.rename = forward(screen, "device_name",
                com.android.settings.R.bool.config_show_device_name);
        mState.openHardware = forward(screen, "device_model",
                com.android.settings.R.bool.config_show_device_model);
        mState.openStorage = () -> mContext.startActivity(
                new Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
                        .setPackage(mContext.getPackageName()));
        mState.openSoftware =
                () -> AboutSectionFragment.open(mContext, AboutSection.SOFTWARE, null);
        mDashboard.setState(mState);
    }

    @Override
    public void onStart() {
        if (!mHome) return;
        // The stock controller has set its intent by now, or removed the row without an updater.
        Preference updates = mScreen.findPreference("enhanced_system_update");
        ((AboutHeroPreference) mScreen.findPreference("enhanced_hero")).setOpenUpdates(
                updates == null || updates.getIntent() == null ? null : updates::performClick);
        mContext.getContentResolver().registerContentObserver(
                Settings.Global.getUriFor(Settings.Global.DEVICE_NAME), false, mNameObserver);
        mNameObserver.onChange(true);
        StorageManager storage = mContext.getSystemService(StorageManager.class);
        ThreadUtils.postOnBackgroundThread(() -> {
            PrivateStorageInfo info = PrivateStorageInfo.getPrivateStorageInfo(
                    new StorageManagerVolumeProvider(storage));
            ThreadUtils.postOnMainThread(() -> {
                mState.storageTotal = info.totalBytes;
                mState.storageUsed = info.totalBytes - info.freeBytes;
                mDashboard.setState(mState);
            });
        });
    }

    @Override
    public void onStop() {
        if (mHome) mContext.getContentResolver().unregisterContentObserver(mNameObserver);
    }

    private String deviceName() {
        String name = Settings.Global.getString(
                mContext.getContentResolver(), Settings.Global.DEVICE_NAME);
        return TextUtils.isEmpty(name) ? Build.MODEL : name;
    }

    private boolean hasPhone() {
        return (Utils.isMobileDataCapable(mContext) || Utils.isVoiceCapable(mContext))
                && mContext.getSystemService(UserManager.class).isAdminUser();
    }

    private Runnable forward(PreferenceScreen screen, String key, int enabledRes) {
        Preference preference = screen.findPreference(key);
        boolean enabled = mContext.getResources().getBoolean(enabledRes);
        return preference == null || !enabled ? null : preference::performClick;
    }

    private static void hide(PreferenceScreen screen, String key) {
        Preference preference = screen.findPreference(key);
        if (preference != null) preference.setVisible(false);
    }
}
