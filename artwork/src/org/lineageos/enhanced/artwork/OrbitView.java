/*
 * SPDX-FileCopyrightText: 2027 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.artwork;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

/**
 * Jupiter with a moon. The moon either circles the planet or shows how far something is: it starts
 * on the left, passes in front of the planet up to half, and comes back behind it.
 */
public class OrbitView extends View {

    private static final float ORBIT_X = 152;
    private static final float ORBIT_Y = 30.4f;
    private static final float CYCLE_MS = 3600;
    private static final float TAIL = .84f;
    private static final float TAIL_CORE = .33f;
    private static final float STILL_ANGLE = angleAt(1280);
    private static final int TWEEN_MS = 300;
    private static final int STEPS = 720;
    /** Length of the orbit from its left end, for each step of half a turn. */
    private static final float[] LENGTHS = new float[STEPS + 1];

    static {
        for (int i = 1; i <= STEPS; i++) {
            double angle = (i - .5) * Math.PI / STEPS;
            LENGTHS[i] = LENGTHS[i - 1] + (float) Math.hypot(
                    ORBIT_X * Math.sin(angle), ORBIT_Y * Math.cos(angle));
        }
    }

    private final JupiterArtwork mJupiter;
    private final RectF mOrbit = new RectF(-ORBIT_X, -ORBIT_Y, ORBIT_X, ORBIT_Y);
    private final Path mPath = new Path();
    private final Paint mLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mGlow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mHalo = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final DashPathEffect mDots = new DashPathEffect(new float[] {1, 4}, 0);
    // The planet has thousands of points. It is drawn once, then only its finished layers move.
    private final RenderNode mRear = new RenderNode("rear");
    private final RenderNode mPlanet = new RenderNode("planet");

    private final long mStart = SystemClock.uptimeMillis();
    private boolean mLooping = true;
    private float mPercent;
    private float mTarget;
    private ValueAnimator mAnimator;

    public OrbitView(Context context) {
        this(context, null);
    }

    public OrbitView(Context context, AttributeSet attrs) {
        super(context, attrs);
        mJupiter = new JupiterArtwork(context);
        mLine.setStyle(Paint.Style.STROKE);
        mLine.setStrokeCap(Paint.Cap.ROUND);
        mGlow.setShader(new RadialGradient(0, 0, 14, alpha(0, .7f), alpha(2, 0),
                Shader.TileMode.CLAMP));
        mHalo.setShader(new RadialGradient(0, 0, 1, alpha(2, .11f), alpha(2, 0),
                Shader.TileMode.CLAMP));
        mRear.setUseCompositingLayer(true, null);
        mPlanet.setUseCompositingLayer(true, null);
    }

    /** Lets the moon circle the planet. */
    public void setLooping() {
        if (mLooping) return;
        mLooping = true;
        if (mAnimator != null) mAnimator.cancel();
        invalidate();
    }

    /** Shows a progress from 0 to 100. Small steps forward glide. */
    public void setPercent(float percent) {
        float target = Math.min(100, Math.max(0, percent));
        if (!mLooping && target == mTarget) return;
        boolean glide = !mLooping && target > mPercent && target - mPercent <= 5
                && ValueAnimator.areAnimatorsEnabled();
        mLooping = false;
        mTarget = target;
        if (mAnimator != null) mAnimator.cancel();
        if (!glide) {
            mPercent = target;
            invalidate();
            return;
        }
        mAnimator = ValueAnimator.ofFloat(mPercent, target);
        mAnimator.setDuration(TWEEN_MS);
        mAnimator.addUpdateListener(animator -> {
            mPercent = (float) animator.getAnimatedValue();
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
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        setMeasuredDimension(width, resolveSize(
                Math.round(width * JupiterArtwork.HEIGHT / JupiterArtwork.WIDTH), heightSpec));
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        record(mRear, width, height, mJupiter::drawRear);
        record(mPlanet, width, height, canvas -> {
            mJupiter.drawPlanet(canvas);
            mJupiter.drawFront(canvas);
        });
    }

    private interface Layer {
        void draw(Canvas canvas);
    }

    private void record(RenderNode node, int width, int height, Layer layer) {
        node.setPosition(0, 0, width, height);
        Canvas canvas = node.beginRecording(width, height);
        place(canvas, width, height);
        layer.draw(canvas);
        node.endRecording();
    }

    private static void place(Canvas canvas, int width, int height) {
        canvas.translate(width / 2f, height / 2f);
        float scale = Math.min(width / JupiterArtwork.WIDTH, height / JupiterArtwork.HEIGHT);
        canvas.scale(scale, scale);
        canvas.rotate(JupiterArtwork.TILT);
    }

    private void drawLayer(Canvas canvas, RenderNode node, Layer layer) {
        if (canvas.isHardwareAccelerated()) {
            canvas.drawRenderNode(node);
            return;
        }
        int start = canvas.save();
        place(canvas, getWidth(), getHeight());
        layer.draw(canvas);
        canvas.restoreToCount(start);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        boolean moving = mLooping && ValueAnimator.areAnimatorsEnabled();
        float angle = !mLooping ? progressAngle(mPercent)
                : moving ? angleAt(SystemClock.uptimeMillis() - mStart) : STILL_ANGLE;

        int start = canvas.save();
        canvas.scale(getWidth() / 2f, getHeight() / 2f);
        canvas.translate(1, 1);
        canvas.drawCircle(0, 0, 1, mHalo);
        canvas.restoreToCount(start);

        drawLayer(canvas, mRear, mJupiter::drawRear);
        canvas.save();
        place(canvas, getWidth(), getHeight());
        drawHalf(canvas, 1, angle);
        canvas.restoreToCount(start);
        drawLayer(canvas, mPlanet, layer -> {
            mJupiter.drawPlanet(layer);
            mJupiter.drawFront(layer);
        });
        canvas.save();
        place(canvas, getWidth(), getHeight());
        if (!mLooping && angle > Math.PI) drawBehindPlanet(canvas, angle);
        drawHalf(canvas, 0, angle);
        canvas.restoreToCount(start);

        if (moving) postInvalidateOnAnimation();
    }

    /** Draws the front half of the orbit (0) or the rear one (1) up to the moon. */
    private void drawHalf(Canvas canvas, int half, float angle) {
        float pi = (float) Math.PI;
        line(canvas, half * pi, (half + 1) * pi, 1, 1.8f, .36f);

        int turn = mLooping ? (int) Math.floor(angle / pi) : angle <= pi ? 0 : 1;
        boolean active = Math.floorMod(turn, 2) == half;
        if (!mLooping) {
            float end = Math.min(angle, (half + 1) * pi);
            line(canvas, half * pi, end, 8, 6.8f, .64f);
            line(canvas, half * pi, end, 1, 3.5f, 1);
        }
        // The tail can still be on the half that the moon just left.
        int part = active ? turn : turn - 1;
        if (mLooping || part >= 0) {
            float end = Math.min(angle, (part + 1) * pi);
            float tail = Math.max(part * pi, angle - TAIL);
            line(canvas, tail, end, 8, 6.8f, .7f);
            line(canvas, tail, end, 2, 3.7f, 1);
            line(canvas, Math.max(part * pi, angle - TAIL_CORE), end, 0, 2.4f, 1);
        }
        if (active) {
            int start = canvas.save();
            moveToMoon(canvas, angle);
            canvas.drawCircle(0, 0, 14, mGlow);
            circle(canvas, 6.7f, 1, 1);
            ring(canvas, 6.7f, 8, 2.1f);
            circle(canvas, 3.5f, 0, 1);
            canvas.restoreToCount(start);
        }
    }

    /** Hints at the way of the moon while the planet covers it. */
    private void drawBehindPlanet(Canvas canvas, float angle) {
        int start = canvas.save();
        mJupiter.clipToPlanet(canvas);
        float pi = (float) Math.PI;
        line(canvas, pi, angle, 8, 4.5f, .55f);
        mLine.setPathEffect(mDots);
        line(canvas, pi, angle, 0, 2, .86f);
        mLine.setPathEffect(null);
        moveToMoon(canvas, angle);
        circle(canvas, 6.7f, 8, .75f);
        ring(canvas, 6.7f, 8, 2.1f);
        ring(canvas, 5.6f, 0, 1.9f);
        circle(canvas, 1.9f, 0, 1);
        canvas.restoreToCount(start);
    }

    private void line(Canvas canvas, float from, float to, int tone, float width, float alpha) {
        if (to <= from) return;
        mPath.rewind();
        mPath.addArc(mOrbit, 180 - (float) Math.toDegrees(from),
                -(float) Math.toDegrees(to - from));
        mLine.setColor(alpha(tone, alpha));
        mLine.setStrokeWidth(width);
        canvas.drawPath(mPath, mLine);
    }

    private void circle(Canvas canvas, float radius, int tone, float alpha) {
        mFill.setColor(alpha(tone, alpha));
        canvas.drawCircle(0, 0, radius, mFill);
    }

    private void ring(Canvas canvas, float radius, int tone, float width) {
        mLine.setColor(mJupiter.tone(tone));
        mLine.setStrokeWidth(width);
        canvas.drawCircle(0, 0, radius, mLine);
    }

    private void moveToMoon(Canvas canvas, float angle) {
        canvas.translate(-ORBIT_X * (float) Math.cos(angle), ORBIT_Y * (float) Math.sin(angle));
    }

    private int alpha(int tone, float alpha) {
        return JupiterArtwork.alpha(mJupiter.tone(tone), alpha);
    }

    private static float angleAt(float millis) {
        // Whole turns do not matter, and a small number stays exact.
        return ((millis % CYCLE_MS) / CYCLE_MS * 2 - .32f) * (float) Math.PI;
    }

    /** Spreads the percents evenly over the length of the orbit, not over its angle. */
    private static float progressAngle(float percent) {
        float halves = percent / 50;
        int half = (int) halves;
        float goal = (halves - half) * LENGTHS[STEPS];
        int step = 1;
        while (step < STEPS && LENGTHS[step] < goal) step++;
        float share = (goal - LENGTHS[step - 1]) / (LENGTHS[step] - LENGTHS[step - 1]);
        return (float) Math.PI * (half + (step - 1 + share) / STEPS);
    }
}
