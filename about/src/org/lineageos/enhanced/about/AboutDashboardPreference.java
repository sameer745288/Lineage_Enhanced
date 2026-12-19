/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.about;

import android.content.Context;
import android.text.format.Formatter;
import android.util.AttributeSet;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.Nullable;
import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.android.settingslib.widget.GroupSectionDividerMixin;

import java.text.NumberFormat;

/** Hardware tiles. {@link AboutHomeController} supplies the values and the actions. */
public class AboutDashboardPreference extends Preference implements GroupSectionDividerMixin {

    static class State {
        String deviceName = "";
        String model = "";
        String processor = "";
        String memory = "";
        String androidVersion = "";
        /** Zero until the storage service answers. */
        long storageTotal;
        long storageUsed;
        /** Null when the action is not available, which makes the tile plain text. */
        @Nullable Runnable rename;
        @Nullable Runnable openHardware;
        @Nullable Runnable openStorage;
        @Nullable Runnable openSoftware;
    }

    private State mState = new State();

    public AboutDashboardPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
        setLayoutResource(R.layout.about_dashboard);
        setSelectable(false);
    }

    void setState(State state) {
        mState = state;
        notifyChanged();
    }

    @Override
    public void onBindViewHolder(PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        Context context = getContext();
        State state = mState;

        View name = holder.findViewById(R.id.about_tile_name);
        bindTile(name, R.drawable.ic_about_device, state.deviceName, context.getString(
                com.android.settings.R.string.my_device_info_device_name_preference_title),
                false, state.rename);
        if (state.rename != null) {
            AboutLinks.describeClick(name, context.getString(R.string.about_rename));
        }
        bindTile(holder.findViewById(R.id.about_tile_model), R.drawable.ic_about_model,
                state.model, context.getString(com.android.settings.R.string.model_info),
                true, state.openHardware);
        bindTile(holder.findViewById(R.id.about_tile_processor), R.drawable.ic_about_processor,
                state.processor, context.getString(R.string.about_processor),
                false, state.openHardware);
        bindTile(holder.findViewById(R.id.about_tile_memory), R.drawable.ic_about_memory,
                state.memory, context.getString(R.string.about_memory),
                true, state.openHardware);
        bindStorage(holder, state);

        setText(holder, R.id.about_android_number, state.androidVersion);
        holder.findViewById(R.id.about_android_number)
                .setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        setText(holder, R.id.about_android_title,
                context.getString(R.string.about_android_version, state.androidVersion));
        bindClick(holder.findViewById(R.id.about_android), state.openSoftware);
    }

    private void bindStorage(PreferenceViewHolder holder, State state) {
        Context context = getContext();
        boolean known = state.storageTotal > 0;
        float fraction = AboutInfo.usedFraction(state.storageUsed, state.storageTotal);
        setText(holder, R.id.about_storage_label,
                context.getString(com.android.settings.R.string.storage_settings));
        setText(holder, R.id.about_storage_value, !known ? "" : context.getString(
                R.string.about_storage_value,
                Formatter.formatShortFileSize(context, state.storageUsed),
                Formatter.formatShortFileSize(context, state.storageTotal)));
        setText(holder, R.id.about_storage_used, !known ? "" : context.getString(
                R.string.about_storage_used, NumberFormat.getPercentInstance().format(fraction)));
        setText(holder, R.id.about_storage_free, !known ? "" : context.getString(
                R.string.about_storage_available, Formatter.formatShortFileSize(
                        context, state.storageTotal - state.storageUsed)));
        ((StorageMeterView) holder.findViewById(R.id.about_storage_meter)).setFraction(fraction);
        bindClick(holder.findViewById(R.id.about_storage), state.openStorage);
    }

    private void bindTile(View tile, @DrawableRes int icon, String value, String label,
            boolean tonal, @Nullable Runnable action) {
        ImageView iconView = tile.findViewById(R.id.about_tile_icon);
        TextView valueView = tile.findViewById(R.id.about_tile_value);
        TextView labelView = tile.findViewById(R.id.about_tile_label);
        iconView.setImageResource(icon);
        valueView.setText(value);
        labelView.setText(label);
        if (tonal) {
            int color = getContext().getColor(R.color.about_tonal_tile_text);
            tile.setBackgroundResource(R.drawable.about_tonal_tile_background);
            iconView.setColorFilter(color);
            valueView.setTextColor(color);
            labelView.setTextColor(color);
        }
        bindClick(tile, action);
    }

    private static void bindClick(View view, @Nullable Runnable action) {
        view.setOnClickListener(action == null ? null : v -> action.run());
        view.setClickable(action != null);
        view.setFocusable(true);
    }

    private static void setText(PreferenceViewHolder holder, int id, CharSequence text) {
        ((TextView) holder.findViewById(id)).setText(text);
    }
}
