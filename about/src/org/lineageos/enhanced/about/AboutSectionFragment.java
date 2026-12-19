/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.about;

import android.app.settings.SettingsEnums;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemProperties;

import androidx.annotation.DrawableRes;
import androidx.annotation.StringRes;
import androidx.preference.Preference;
import androidx.preference.PreferenceGroup;
import androidx.preference.PreferenceScreen;

import com.android.settings.SettingsActivity;
import com.android.settings.core.SubSettingLauncher;
import com.android.settings.deviceinfo.aboutphone.MyDeviceInfoFragment;
import com.android.settingslib.drawer.CategoryKey;
import com.android.settingslib.drawer.Tile;

import java.util.ArrayList;
import java.util.List;

/**
 * One detail page of About phone. It is the stock fragment with the stock screen and controllers,
 * reduced to the categories of one {@link AboutSection}.
 */
public class AboutSectionFragment extends MyDeviceInfoFragment {

    private static final String ARG_SECTION = "about_section";

    static void open(Context context, AboutSection section, String highlightKey) {
        Bundle arguments = new Bundle();
        arguments.putString(ARG_SECTION, section.id);
        if (highlightKey != null) {
            arguments.putString(SettingsActivity.EXTRA_FRAGMENT_ARG_KEY, highlightKey);
        }
        new SubSettingLauncher(context)
                .setDestination(AboutSectionFragment.class.getName())
                .setArguments(arguments)
                .setTitleText(title(context, section))
                .setSourceMetricsCategory(SettingsEnums.DEVICEINFO)
                .launch();
    }

    private AboutSection section() {
        Bundle arguments = getArguments();
        return AboutSection.fromId(arguments == null ? null : arguments.getString(ARG_SECTION));
    }

    @Override
    public void onAttach(Context context) {
        super.onAttach(context);
        use(AboutHomeController.class).setDetailPage();
    }

    @Override
    public String getCategoryKey() {
        return CategoryKey.CATEGORY_MY_DEVICE_INFO;
    }

    @Override
    protected boolean displayTile(Tile tile) {
        // Tiles without a group belong to the home page.
        return tile.hasGroupKey() && super.displayTile(tile);
    }

    @Override
    protected void displayResourceTilesToScreen(PreferenceScreen screen) {
        super.displayResourceTilesToScreen(screen);
        // Controllers add the rows of each SIM to a fixed category, and the metadata binding
        // expects the others there, so they can only move now.
        move(screen, "sim_status", "enhanced_sim_category");
        move(screen, "firmware_version", "enhanced_software_category");
        move(screen, "device_model", "enhanced_hidden_category");

        AboutSection section = section();
        screen.setTitle(title(screen.getContext(), section));
        for (String key : List.of("enhanced_hero", "enhanced_dashboard", "enhanced_home_category",
                "enhanced_device_card_category")) {
            screen.findPreference(key).setVisible(false);
        }
        for (String key : section.categories) {
            PreferenceGroup category = screen.findPreference(key);
            category.setVisible(hasVisibleChild(category));
            setIcons(category);
        }
        screen.findPreference("basic_info_category").setTitle(R.string.about_phone_numbers);
        screen.findPreference("device_detail_category")
                .setTitle(R.string.about_section_identifiers);
        screen.findPreference("device_identifiers_category").setTitle(R.string.about_network);
        screen.findPreference("enhanced_credits").setVisible(
                section == AboutSection.LEGAL || section == AboutSection.DEVICE);
        bindBanner(screen.findPreference("enhanced_banner"), section);
    }

    private static void bindBanner(Preference banner, AboutSection section) {
        Context context = banner.getContext();
        if (section == AboutSection.SOFTWARE) {
            banner.setIcon(R.drawable.ic_about_model);
            banner.setTitle(context.getString(R.string.about_android_version,
                    Build.VERSION.RELEASE_OR_PREVIEW_DISPLAY));
            banner.setSummary(AboutInfo.joinPresent(context.getString(R.string.about_brand)
                    + " " + SystemProperties.get("ro.lineage.build.version"),
                    SystemProperties.get("ro.lineage.device")));
        } else if (section == AboutSection.DEVICE) {
            banner.setIcon(R.drawable.ic_about_orbit);
            banner.setTitle(R.string.config_about_device_title);
            banner.setSummary(R.string.config_about_device_summary);
        } else {
            return;
        }
        banner.setVisible(true);
    }

    private static CharSequence title(Context context, AboutSection section) {
        @StringRes int title = switch (section) {
            case SIM -> R.string.about_section_sim;
            case IDENTIFIERS -> R.string.about_section_identifiers;
            case SOFTWARE -> R.string.about_section_software;
            case LEGAL -> R.string.about_section_legal;
            case DEVICE -> R.string.config_about_device_title;
        };
        return context.getText(title);
    }

    /** Moves every preference whose key starts with the prefix, so each SIM slot is included. */
    private static void move(PreferenceScreen screen, String prefix, String targetKey) {
        PreferenceGroup source = screen.findPreference("device_detail_category");
        PreferenceGroup target = screen.findPreference(targetKey);
        List<Preference> moving = new ArrayList<>();
        for (int i = 0; i < source.getPreferenceCount(); i++) {
            Preference preference = source.getPreference(i);
            if (preference.getKey() != null && preference.getKey().startsWith(prefix)) {
                moving.add(preference);
            }
        }
        for (Preference preference : moving) {
            source.removePreference(preference);
            target.addPreference(preference);
        }
    }

    private static boolean hasVisibleChild(PreferenceGroup group) {
        for (int i = 0; i < group.getPreferenceCount(); i++) {
            if (group.getPreference(i).isVisible()) return true;
        }
        return false;
    }

    private static void setIcons(PreferenceGroup group) {
        for (int i = 0; i < group.getPreferenceCount(); i++) {
            Preference preference = group.getPreference(i);
            String key = preference.getKey();
            if (key == null || preference.getIcon() != null) continue;
            if (key.equals("lineage_os_version")) {
                preference.setIcon(lineageLogo(preference.getContext()));
            } else if (icon(key) != 0) {
                preference.setIcon(icon(key));
            }
        }
    }

    @DrawableRes
    private static int icon(String key) {
        if (key.startsWith("phone_number")) return R.drawable.ic_about_phone;
        if (key.startsWith("sim_status")) return R.drawable.ic_about_device;
        if (key.startsWith("imei_info")) return R.drawable.ic_about_identifiers;
        return switch (key) {
            case "eid_info", "fcc_equipment_id" -> R.drawable.ic_about_identifiers;
            case "wifi_ip_address" -> R.drawable.ic_about_network;
            case "saved_accesspoints_wifi_mac_address", "wifi_mac_address" ->
                    R.drawable.ic_about_wifi;
            case "bt_address" -> R.drawable.ic_about_bluetooth;
            case "firmware_version" -> R.drawable.ic_about_model;
            case "build_number" -> R.drawable.ic_about_build;
            case "enhanced_security_patch" -> R.drawable.ic_about_security;
            case "enhanced_kernel_version" -> R.drawable.ic_about_processor;
            case "up_time" -> R.drawable.ic_about_uptime;
            case "enhanced_system_update" -> R.drawable.ic_about_updates;
            case "legal_container" -> R.drawable.ic_about_legal;
            default -> 0;
        };
    }

    /** The logo that LineageParts already ships, or a generic icon without it. */
    private static Drawable lineageLogo(Context context) {
        try {
            Context parts = context.createPackageContext("org.lineageos.lineageparts", 0);
            int id = parts.getResources()
                    .getIdentifier("logo_lineage", "drawable", parts.getPackageName());
            if (id != 0) {
                Drawable logo = parts.getDrawable(id).mutate();
                logo.setTint(context.getColor(R.color.about_icon));
                return logo;
            }
        } catch (PackageManager.NameNotFoundException e) {
            // Fall through to the generic icon.
        }
        return context.getDrawable(R.drawable.ic_about_model);
    }
}
