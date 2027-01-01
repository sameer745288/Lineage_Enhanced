/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.about;

import android.content.Context;
import android.text.format.Formatter;
import android.util.AttributeSet;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.android.settingslib.widget.GroupSectionDividerMixin;

/** Hardware tiles. {@link AboutHomeController} supplies the values and the actions. */
public class AboutDashboardPreference extends Preference implements GroupSectionDividerMixin {

    static class State {
        String deviceName = "";
        String model = "";
        String processor = "";
        String memory = "";
        String androidVersion = "";
        /** Month of the security patch. */
        String securityPatch = "";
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
        bindTile(name, state.deviceName, context.getString(
                com.android.settings.R.string.my_device_info_device_name_preference_title),
                state.rename);
        if (state.rename != null) {
            AboutLinks.describeClick(name, context.getString(R.string.about_rename));
        }
        bindTile(holder.findViewById(R.id.about_tile_model), state.model,
                context.getString(com.android.settings.R.string.model_info), state.openHardware);
        // On a narrow screen, "Gen 3" moves to the next line as a whole.
        bindTile(holder.findViewById(R.id.about_tile_processor),
                state.processor.replaceFirst(" (?=\\S+$)", "\u00a0"),
                context.getString(R.string.about_processor), state.openHardware);
        bindTile(holder.findViewById(R.id.about_tile_memory), state.memory,
                context.getString(R.string.about_memory), state.openHardware);
        bindStorage(holder, state);

        setText(holder, R.id.about_android_number, state.androidVersion);
        setText(holder, R.id.about_android_patch, state.securityPatch.isEmpty() ? ""
                : context.getString(R.string.about_security_patch, state.securityPatch));
        bindClick(holder.findViewById(R.id.about_android), state.openSoftware);
    }

    private void bindStorage(PreferenceViewHolder holder, State state) {
        Context context = getContext();
        boolean known = state.storageTotal > 0;
        setText(holder, R.id.about_storage_label,
                context.getString(com.android.settings.R.string.storage_settings));
        setText(holder, R.id.about_storage_free, !known ? "" : context.getString(
                R.string.about_storage_free, Formatter.formatShortFileSize(
                        context, state.storageTotal - state.storageUsed)));
        setText(holder, R.id.about_storage_used, !known ? "" : context.getString(
                R.string.about_storage_used,
                Formatter.formatShortFileSize(context, state.storageUsed),
                Formatter.formatShortFileSize(context, state.storageTotal)));
        ((StorageMeterView) holder.findViewById(R.id.about_storage_meter)).setFraction(
                AboutInfo.usedFraction(state.storageUsed, state.storageTotal));
        bindClick(holder.findViewById(R.id.about_storage), state.openStorage);
    }

    private static void bindTile(View tile, String value, String label,
            @Nullable Runnable action) {
        ((TextView) tile.findViewById(R.id.about_tile_label)).setText(label);
        ((TextView) tile.findViewById(R.id.about_tile_value)).setText(value);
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
