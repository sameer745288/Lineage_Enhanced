/*
 * SPDX-FileCopyrightText: 2027 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.artwork;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;

import androidx.core.graphics.PathParser;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Jupiter with a dust ring, in the colors of the system. The planet's center is at 0, 0 and the
 * whole picture is {@link #WIDTH} by {@link #HEIGHT}. The shapes come from artwork/jupiter.svg.
 */
public final class JupiterArtwork {

    public static final float WIDTH = 352;
    public static final float HEIGHT = 212;
    public static final float RADIUS_X = 100;
    public static final float RADIUS_Y = 94;
    public static final float TILT = -24;

    /** Lightness of the nine tones of the picture, from light to dark. */
    private static final int[] TONES = {94, 86, 79, 71, 62, 53, 44, 33, 24};
    private static final int SHADE_TONE = 9;
    private static final int POLAR_TONE = 15;

    /** A filled shape, or a line if it has a width. */
    private record Shape(Path path, float width, boolean round, int color) {}

    private final Context mContext;
    private final List<Shape> mRear = new ArrayList<>();
    private final List<Shape> mPlanet = new ArrayList<>();
    private final List<Shape> mFront = new ArrayList<>();
    private final Path mOutline = new Path();
    private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mPolar = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint mShade = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);

    public JupiterArtwork(Context context) {
        mContext = context;
        mLine.setStyle(Paint.Style.STROKE);
        mOutline.addOval(-RADIUS_X, -RADIUS_Y, RADIUS_X, RADIUS_Y, Path.Direction.CW);
        load();

        int polar = tone(android.R.color.system_accent2_500, POLAR_TONE);
        mPolar.setShader(new LinearGradient(0, -RADIUS_Y, 0, RADIUS_Y,
                new int[] {alpha(polar, .3f), alpha(polar, 0), alpha(polar, 0), alpha(polar, .32f)},
                new float[] {0, .28f, .75f, 1}, Shader.TileMode.CLAMP));
        // The light comes from the top left.
        int shade = tone(android.R.color.system_accent2_500, SHADE_TONE);
        RadialGradient light = new RadialGradient(.32f, .3f, .73f,
                new int[] {alpha(Color.WHITE, .13f), alpha(Color.WHITE, 0), alpha(shade, .08f),
                        alpha(shade, .24f), alpha(shade, .38f)},
                new float[] {0, .48f, .78f, .94f, 1}, Shader.TileMode.CLAMP);
        Matrix bounds = new Matrix();
        bounds.setScale(2 * RADIUS_X, 2 * RADIUS_Y);
        bounds.postTranslate(-RADIUS_X, -RADIUS_Y);
        light.setLocalMatrix(bounds);
        mShade.setShader(light);
    }

    /** One of the nine tones of the picture, 0 is the lightest. */
    public int tone(int index) {
        return tone(android.R.color.system_accent1_500, TONES[index]);
    }

    public void draw(Canvas canvas) {
        int start = canvas.save();
        canvas.rotate(TILT);
        drawRear(canvas);
        drawPlanet(canvas);
        drawFront(canvas);
        canvas.restoreToCount(start);
    }

    // The layers on their own, for a picture with something in between. These do not tilt.

    void drawRear(Canvas canvas) {
        draw(canvas, mRear);
    }

    void drawPlanet(Canvas canvas) {
        int start = canvas.save();
        clipToPlanet(canvas);
        draw(canvas, mPlanet);
        canvas.drawPath(mOutline, mPolar);
        canvas.drawPath(mOutline, mShade);
        canvas.restoreToCount(start);
    }

    void drawFront(Canvas canvas) {
        draw(canvas, mFront);
    }

    void clipToPlanet(Canvas canvas) {
        canvas.clipPath(mOutline);
    }

    static int alpha(int color, float alpha) {
        return Color.argb(Math.round(alpha * 255), Color.red(color), Color.green(color),
                Color.blue(color));
    }

    private void draw(Canvas canvas, List<Shape> shapes) {
        for (int i = 0; i < shapes.size(); i++) {
            Shape shape = shapes.get(i);
            Paint paint = shape.width > 0 ? mLine : mFill;
            paint.setColor(shape.color);
            paint.setStrokeWidth(shape.width);
            paint.setStrokeCap(shape.round ? Paint.Cap.ROUND : Paint.Cap.BUTT);
            canvas.drawPath(shape.path, paint);
        }
    }

    /** Reads the shapes. artwork/generate.py tells what is on a line. */
    private void load() {
        Matrix spot = new Matrix();
        spot.setRotate(4);
        spot.postTranslate(-38, 42);
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                mContext.getResources().openRawResource(R.raw.lineage_enhanced_jupiter)))) {
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                String[] parts = line.split(" ", 6);
                Path path = PathParser.createPathFromPathData(parts[5]);
                if (parts[0].equals("s")) path.transform(spot);
                List<Shape> layer = switch (parts[0]) {
                    case "r" -> mRear;
                    case "f" -> mFront;
                    default -> mPlanet;
                };
                layer.add(new Shape(path, Float.parseFloat(parts[3]), parts[4].equals("1"),
                        alpha(tone(Integer.parseInt(parts[1])), Float.parseFloat(parts[2]))));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The system color with another lightness. */
    private int tone(int color, int lightness) {
        return ColorStateList.valueOf(mContext.getColor(color)).withLStar(lightness)
                .getDefaultColor();
    }
}
