/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.about;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.PathInterpolator;

/** Two rounded bars: the used and the free share of the storage. */
public class StorageMeterView extends View {

    private static final int TRACK_ALPHA = 71;

    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float mGap;
    private final int mUsedColor;
    private final int mTrackColor;
    private float mShown;
    private float mTarget;
    private ValueAnimator mAnimator;

    public StorageMeterView(Context context, AttributeSet attrs) {
        super(context, attrs);
        mGap = 4 * getResources().getDisplayMetrics().density;
        mUsedColor = context.getColor(R.color.about_icon);
        mTrackColor = context.getColor(R.color.about_tile_label);
    }

    void setFraction(float fraction) {
        if (fraction == mTarget) return;
        mTarget = fraction;
        if (mAnimator != null) mAnimator.cancel();
        if (!ValueAnimator.areAnimatorsEnabled()) {
            mShown = fraction;
            invalidate();
            return;
        }
        mAnimator = ValueAnimator.ofFloat(mShown, fraction);
        mAnimator.setDuration(500);
        mAnimator.setInterpolator(new PathInterpolator(0.2f, 0f, 0f, 1f));
        mAnimator.addUpdateListener(animator -> {
            mShown = (float) animator.getAnimatedValue();
            invalidate();
        });
        mAnimator.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (mAnimator != null) mAnimator.end();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (getLayoutDirection() == LAYOUT_DIRECTION_RTL) {
            canvas.scale(-1, 1, getWidth() / 2f, 0);
        }
        float split = getWidth() * mShown;
        // Each bar needs its two round ends. Without room for them, one bar fills the view.
        float least = getHeight();
        if (mShown > 0) split = Math.clamp(split, least, getWidth());
        float trackStart = split > 0 ? split + mGap : 0;
        if (getWidth() - trackStart < least) {
            if (mShown < 1) {
                trackStart = getWidth() - least;
                split = trackStart - mGap;
            } else {
                trackStart = getWidth();
                split = getWidth();
            }
        }
        bar(canvas, 0, split, mUsedColor, 255);
        bar(canvas, trackStart, getWidth(), mTrackColor, TRACK_ALPHA);
    }

    private void bar(Canvas canvas, float start, float end, int color, int alpha) {
        if (end <= start) return;
        float radius = getHeight() / 2f;
        mPaint.setColor(color);
        mPaint.setAlpha(alpha);
        canvas.drawRoundRect(start, 0, end, getHeight(), radius, radius, mPaint);
    }
}
