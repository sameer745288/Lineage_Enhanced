/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.about;

import android.content.Context;
import android.util.AttributeSet;

import androidx.preference.Preference;

import com.android.settingslib.widget.GroupSectionDividerMixin;

/** Introduction of a detail page. */
public class AboutBannerPreference extends Preference implements GroupSectionDividerMixin {

    public AboutBannerPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
        setLayoutResource(R.layout.about_banner);
        setSelectable(false);
    }
}
