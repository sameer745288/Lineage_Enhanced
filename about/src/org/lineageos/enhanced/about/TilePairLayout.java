/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.about;

import android.content.Context;
import android.content.res.Configuration;
import android.util.AttributeSet;
import android.view.View;
import android.widget.LinearLayout;

/** Two tiles side by side, or stacked when the text is large or the window is narrow. */
public class TilePairLayout extends LinearLayout {

    public TilePairLayout(Context context, AttributeSet attrs) {
        super(context, attrs);
        setBaselineAligned(false);
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        Configuration config = getResources().getConfiguration();
        boolean stacked = config.fontScale > 1.3f || config.screenWidthDp < 340;
        setOrientation(stacked ? VERTICAL : HORIZONTAL);
        int gap = getResources().getDimensionPixelSize(R.dimen.about_gap);
        for (int i = 0; i < getChildCount(); i++) {
            View tile = getChildAt(i);
            LayoutParams params = stacked
                    ? new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
                    : new LayoutParams(0, LayoutParams.MATCH_PARENT, i == 0 ? 1.4f : 1f);
            if (i > 0) {
                if (stacked) params.topMargin = gap; else params.setMarginStart(gap);
            }
            tile.setLayoutParams(params);
        }
    }
}
