/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.about;

import android.content.Context;
import android.os.SystemProperties;
import android.util.AttributeSet;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.android.settingslib.widget.GroupSectionDividerMixin;

/** LineageOS card with the version that the build itself reports. Opens the system updates. */
public class AboutHeroPreference extends Preference implements GroupSectionDividerMixin {

    @Nullable private Runnable mOpenUpdates;

    public AboutHeroPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
        setLayoutResource(R.layout.about_hero);
        setSelectable(false);
    }

    /** @param openUpdates null when this user cannot update the system */
    void setOpenUpdates(@Nullable Runnable openUpdates) {
        mOpenUpdates = openUpdates;
        notifyChanged();
    }

    @Override
    public void onBindViewHolder(PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        Context context = getContext();
        ((TextView) holder.findViewById(R.id.about_hero_version)).setText(AboutInfo.joinPresent(
                SystemProperties.get("ro.lineage.build.version"),
                SystemProperties.get("ro.lineage.device")));

        String type = SystemProperties.get("ro.lineage.releasetype");
        TextView build = (TextView) holder.findViewById(R.id.about_hero_build);
        build.setVisibility(type.isEmpty() ? View.GONE : View.VISIBLE);
        build.setText(type.equals("UNOFFICIAL") ? context.getString(R.string.about_unofficial)
                : context.getString(R.string.about_build_type, type));

        TextView chip = (TextView) holder.findViewById(R.id.about_hero_chip);
        chip.setText(context.getString(R.string.about_by_author,
                context.getString(R.string.about_author)));
        AboutLinks.bindProfileChip(chip);

        View card = holder.findViewById(R.id.about_hero_card);
        card.setOnClickListener(mOpenUpdates == null ? null : v -> mOpenUpdates.run());
        card.setClickable(mOpenUpdates != null);
        if (mOpenUpdates != null) {
            AboutLinks.describeClick(card, context.getString(R.string.about_open_updates));
        }
    }
}
