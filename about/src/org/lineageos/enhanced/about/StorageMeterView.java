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

/** Segmented share of the storage in use. The text next to it says the same to screen readers. */
public class StorageMeterView extends View {

    private static final int SEGMENTS = 20;

    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float mGap;
    private final float mRadius;
    private final int mUsedColor;
    private final int mTrackColor;
    private float mFilled;
    private int mTarget;
    private ValueAnimator mAnimator;

    public StorageMeterView(Context context, AttributeSet attrs) {
        super(context, attrs);
        float density = getResources().getDisplayMetrics().density;
        mGap = 3 * density;
        mRadius = 3 * density;
        mUsedColor = context.getColor(R.color.about_icon);
        mTrackColor = context.getColor(R.color.about_meter_track);
    }

    void setFraction(float fraction) {
        int target = AboutInfo.filledSegments(fraction, SEGMENTS);
        if (target == mTarget) return;
        mTarget = target;
        if (mAnimator != null) mAnimator.cancel();
        if (!ValueAnimator.areAnimatorsEnabled()) {
            mFilled = target;
            invalidate();
            return;
        }
        mAnimator = ValueAnimator.ofFloat(mFilled, target);
        mAnimator.setDuration(500);
        mAnimator.setInterpolator(new PathInterpolator(0.2f, 0f, 0f, 1f));
        mAnimator.addUpdateListener(animator -> {
            mFilled = (float) animator.getAnimatedValue();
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
        float width = (getWidth() - mGap * (SEGMENTS - 1)) / SEGMENTS;
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        for (int i = 0; i < SEGMENTS; i++) {
            float left = (rtl ? SEGMENTS - 1 - i : i) * (width + mGap);
            mPaint.setColor(mTrackColor);
            canvas.drawRoundRect(left, 0, left + width, getHeight(), mRadius, mRadius, mPaint);
            float share = Math.min(1f, Math.max(0f, mFilled - i));
            if (share > 0f) {
                mPaint.setColor(mUsedColor);
                mPaint.setAlpha(Math.round(share * mPaint.getAlpha()));
                canvas.drawRoundRect(left, 0, left + width, getHeight(), mRadius, mRadius, mPaint);
            }
        }
    }
}
