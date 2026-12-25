/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.about;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.util.AttributeSet;
import android.view.View;

/**
 * Jupiter in the bottom end corner of the card. Keeps the 340:145 card ratio, and fills the card
 * when large text makes it taller.
 */
public class HeroArtworkView extends View {

    private static final int MAX_HEIGHT_DP = 220;

    private final JupiterArtwork mArtwork;

    public HeroArtworkView(Context context, AttributeSet attrs) {
        super(context, attrs);
        int[] colors = new int[JupiterArtwork.TONES.length];
        for (int i = 0; i < colors.length; i++) {
            colors[i] = tone(R.color.lineage_card_planet, JupiterArtwork.TONES[i]);
        }
        mArtwork = new JupiterArtwork(colors,
                tone(R.color.lineage_card_shade, JupiterArtwork.SHADE_TONE),
                tone(R.color.lineage_card_shade, JupiterArtwork.POLAR_TONE));
        // Draws the many small shapes once. Scrolling then only moves the finished layer.
        setLayerType(LAYER_TYPE_HARDWARE, null);
    }

    /** The system color with another lightness. */
    private int tone(int color, int lightness) {
        return ColorStateList.valueOf(getContext().getColor(color)).withLStar(lightness)
                .getDefaultColor();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        int max = Math.round(MAX_HEIGHT_DP * getResources().getDisplayMetrics().density);
        int height = MeasureSpec.getMode(heightSpec) == MeasureSpec.EXACTLY
                ? MeasureSpec.getSize(heightSpec) : Math.min(max, width * 145 / 340);
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        // As wide as the card, but not larger than fits a very wide card of limited height.
        float scale = Math.min((float) getWidth() / JupiterArtwork.WIDTH,
                getHeight() * 340f / 145f / JupiterArtwork.WIDTH);
        if (getLayoutDirection() == LAYOUT_DIRECTION_RTL) {
            canvas.scale(-1, 1, getWidth() / 2f, 0);
        }
        canvas.translate(getWidth(), getHeight());
        canvas.scale(scale, scale);
        canvas.translate(-JupiterArtwork.WIDTH, -JupiterArtwork.HEIGHT);
        mArtwork.draw(canvas);
    }
}
