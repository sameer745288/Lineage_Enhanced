/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.about;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.ImageView;

/** Keeps the 340:145 artwork ratio, and fills the card when large text makes it taller. */
public class HeroArtworkView extends ImageView {

    private static final int MAX_HEIGHT_DP = 220;

    public HeroArtworkView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        int max = Math.round(MAX_HEIGHT_DP * getResources().getDisplayMetrics().density);
        int height = MeasureSpec.getMode(heightSpec) == MeasureSpec.EXACTLY
                ? MeasureSpec.getSize(heightSpec) : Math.min(max, width * 145 / 340);
        setMeasuredDimension(width, height);
    }
}
