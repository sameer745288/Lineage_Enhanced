/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.about;

import android.content.Context;
import android.graphics.Canvas;
import android.util.AttributeSet;
import android.view.View;

import org.lineageos.enhanced.artwork.JupiterArtwork;

/** Jupiter at the end of the card, partly outside of it. Also gives the card its height. */
public class HeroArtworkView extends View {

    private static final float ASPECT = .5637f;
    private static final int MIN_HEIGHT_DP = 185;
    private static final int MAX_HEIGHT_DP = 220;
    /** Width of the picture, and the place of the planet's center, as shares of the card. */
    private static final float PICTURE_WIDTH = .93f;
    private static final float CENTER_X = .905f;
    private static final float CENTER_Y = .57f;

    private final JupiterArtwork mArtwork;

    public HeroArtworkView(Context context, AttributeSet attrs) {
        super(context, attrs);
        mArtwork = new JupiterArtwork(context);
        // Draws the many small shapes once. Scrolling then only moves the finished layer.
        setLayerType(LAYER_TYPE_HARDWARE, null);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        float density = getResources().getDisplayMetrics().density;
        int height = MeasureSpec.getMode(heightSpec) == MeasureSpec.EXACTLY
                ? MeasureSpec.getSize(heightSpec)
                : Math.round(Math.clamp(width * ASPECT, MIN_HEIGHT_DP * density,
                        MAX_HEIGHT_DP * density));
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        // On a very wide card the height limits the picture.
        float width = Math.min(getWidth(), getHeight() / ASPECT);
        if (getLayoutDirection() == LAYOUT_DIRECTION_RTL) {
            canvas.scale(-1, 1, getWidth() / 2f, 0);
        }
        canvas.translate(getWidth() - width * (1 - CENTER_X), getHeight() * CENTER_Y);
        float scale = width * PICTURE_WIDTH / JupiterArtwork.WIDTH;
        canvas.scale(scale, scale);
        mArtwork.draw(canvas);
    }
}
