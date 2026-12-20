/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.about;

import android.content.Context;
import android.graphics.Typeface;
import android.os.SystemProperties;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.style.MetricAffectingSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.util.AttributeSet;
import android.widget.TextView;

import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.android.settingslib.widget.GroupSectionDividerMixin;

/** LineageOS card with the version that the build itself reports. */
public class AboutHeroPreference extends Preference implements GroupSectionDividerMixin {

    public AboutHeroPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
        setLayoutResource(R.layout.about_hero);
        setSelectable(false);
    }

    @Override
    public void onBindViewHolder(PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        Context context = getContext();
        ((TextView) holder.findViewById(R.id.about_hero_title)).setText(title(context));
        ((TextView) holder.findViewById(R.id.about_hero_version)).setText(AboutInfo.joinPresent(
                SystemProperties.get("ro.lineage.build.version"),
                SystemProperties.get("ro.lineage.releasetype"),
                SystemProperties.get("ro.lineage.device")));
        TextView chip = (TextView) holder.findViewById(R.id.about_hero_chip);
        chip.setText(context.getString(R.string.about_by_author,
                context.getString(R.string.about_author)));
        AboutLinks.bindProfileChip(chip);
    }

    private static CharSequence title(Context context) {
        SpannableStringBuilder title =
                new SpannableStringBuilder(context.getString(R.string.about_brand)).append(' ');
        int start = title.length();
        title.append(context.getString(R.string.about_brand_suffix));
        title.setSpan(new RelativeSizeSpan(0.1f), start - 1, start,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        title.setSpan(new RelativeSizeSpan(0.42f), start, title.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        title.setSpan(new RaisedSpan(), start, title.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        title.setSpan(new StyleSpan(Typeface.ITALIC), start, title.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return title;
    }

    /** Lifts the small text above the capitals. SuperscriptSpan stops halfway up the letters. */
    private static class RaisedSpan extends MetricAffectingSpan {
        @Override
        public void updateDrawState(TextPaint paint) {
            paint.baselineShift += (int) (paint.ascent() * 1.5f);
        }

        @Override
        public void updateMeasureState(TextPaint paint) {
            updateDrawState(paint);
        }
    }
}
