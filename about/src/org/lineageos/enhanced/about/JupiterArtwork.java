/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.about;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;

import androidx.core.graphics.PathParser;

import java.util.ArrayList;
import java.util.List;

/**
 * Jupiter with dust rings, its moons and a few stars, on a 400 x 174 field. The clouds and the dust
 * come from fixed seeds, so they are the same on every phone. All shapes are made once; drawing
 * allocates nothing.
 */
final class JupiterArtwork {

    static final float WIDTH = 400f;
    static final float HEIGHT = 174f;

    /** The lightness of each color, from the lightest cloud to the darkest storm. */
    static final int[] TONES = {94, 86, 79, 71, 62, 53, 44, 33, 24};
    static final int SHADE_TONE = 9;
    static final int POLAR_TONE = 15;

    private static final float PLANET_X = 371f;
    private static final float PLANET_Y = 105f;
    private static final float PLANET_SCALE = 0.89f;
    private static final float TILT = -24f;
    private static final float RADIUS_X = 100f;
    private static final float RADIUS_Y = 94f;
    private static final float RING_FLATTENING = 0.158f;

    private static final int[] BAND_EDGES = {-110, -90, -84, -78, -73, -68, -64, -59, -55, -51, -46,
            -40, -36, -31, -27, -22, -17, -13, -9, -5, 0, 4, 9, 14, 18, 22, 27, 32, 37, 43, 48, 53,
            59, 63, 67, 73, 77, 82, 87, 92, 110};
    private static final String BAND_TONES = "76546324531243654621201245645321354245678";
    private static final int BAND_POINTS = 111;

    /** Inner radius, outer radius, tone and opacity. */
    private static final float[][] RINGS = {{106, 120, 5, .07f}, {120, 140, 4, .14f},
            {140, 149, 5, .23f}, {149, 156, 6, .35f}, {156, 170, 4, .1f}};
    /** Radius, tone, width and opacity. The last two are only in front of the planet. */
    private static final float[][] RINGLETS = {{153, 7, .85f, .32f}, {146, 0, .7f, .85f},
            {160, 5, .55f, .52f}, {135, 3, .45f, .4f}, {150, 0, .8f, .25f}, {154, 8, .4f, .55f}};
    private static final int REAR_RINGLETS = 4;

    private static final String SPARK =
            "M0-6Q.8-.8 5.5 0Q.8.8 0 6Q-.8.8-5.5 0Q-.8-.8 0-6Z";

    /** A filled shape, or a line if it has a width. */
    private record Shape(Path path, float width, int color) {}

    private record Dot(float x, float y, float radius, int color) {}

    private final int[] mColors;
    private final List<Shape> mStars = new ArrayList<>();
    private final List<Shape> mRearRings = new ArrayList<>();
    private final List<Dot> mRearDust = new ArrayList<>();
    private final List<Shape> mBands = new ArrayList<>();
    private final List<Shape> mClouds = new ArrayList<>();
    private final List<Shape> mRedSpot = new ArrayList<>();
    private final List<Shape> mFrontRings = new ArrayList<>();
    private final List<Dot> mFrontDust = new ArrayList<>();
    private final List<Shape> mMoons = new ArrayList<>();
    private final Path mPlanet = oval(0, 0, RADIUS_X, RADIUS_Y);
    private final Paint mFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mBand = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mPolar = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint mShade = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private long mSeed;

    /** @param colors one color for each of {@link #TONES} */
    JupiterArtwork(int[] colors, int shade, int polar) {
        mColors = colors;
        mLine.setStyle(Paint.Style.STROKE);
        mBand.setStyle(Paint.Style.FILL_AND_STROKE);
        mBand.setStrokeWidth(0.5f);

        addStars();
        mSeed = 7488;
        addBands();
        addStreaks();
        addSwirls();
        addRedSpot();
        addRings(mRearRings, false);
        addRings(mFrontRings, true);
        mSeed = 389;
        addDust();
        addMoons();

        mPolar.setShader(new LinearGradient(0, -RADIUS_Y, 0, RADIUS_Y,
                new int[] {alpha(polar, .3f), alpha(polar, 0), alpha(polar, 0), alpha(polar, .32f)},
                new float[] {0, .28f, .75f, 1}, Shader.TileMode.CLAMP));
        // The light comes from the top left.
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

    void draw(Canvas canvas) {
        draw(canvas, mStars);

        int system = canvas.save();
        canvas.translate(PLANET_X, PLANET_Y);
        canvas.scale(PLANET_SCALE, PLANET_SCALE);
        canvas.rotate(TILT);
        draw(canvas, mRearRings);
        drawDust(canvas, mRearDust);

        int planet = canvas.save();
        canvas.clipPath(mPlanet);
        for (int i = 0; i < mBands.size(); i++) {
            Shape band = mBands.get(i);
            mBand.setColor(band.color);
            canvas.drawPath(band.path, mBand);
        }
        mLine.setStrokeCap(Paint.Cap.ROUND);
        draw(canvas, mClouds);
        mLine.setStrokeCap(Paint.Cap.BUTT);
        draw(canvas, mRedSpot);
        canvas.drawPath(mPlanet, mPolar);
        canvas.drawPath(mPlanet, mShade);
        canvas.restoreToCount(planet);

        draw(canvas, mFrontRings);
        drawDust(canvas, mFrontDust);
        canvas.restoreToCount(system);

        draw(canvas, mMoons);
    }

    private void draw(Canvas canvas, List<Shape> shapes) {
        for (int i = 0; i < shapes.size(); i++) {
            Shape shape = shapes.get(i);
            Paint paint = shape.width > 0 ? mLine : mFill;
            paint.setColor(shape.color);
            paint.setStrokeWidth(shape.width);
            canvas.drawPath(shape.path, paint);
        }
    }

    private void drawDust(Canvas canvas, List<Dot> dust) {
        for (int i = 0; i < dust.size(); i++) {
            Dot dot = dust.get(i);
            mFill.setColor(dot.color);
            canvas.drawCircle(dot.x, dot.y, dot.radius, mFill);
        }
    }

    private void addStars() {
        int color = tone(6, .75f);
        float[][] sparks = {{290, 23, .78f}, {219, 131, .62f}, {190, 155, .38f}};
        for (float[] spark : sparks) {
            Matrix place = new Matrix();
            place.setScale(spark[2], spark[2]);
            place.postTranslate(spark[0], spark[1]);
            mStars.add(new Shape(parse(SPARK, place), 0, color));
        }
        float[][] dots = {{274, 63, 1.3f}, {254, 116, 1.2f}, {205, 119, .9f}, {315, 11, 1.2f}};
        for (float[] dot : dots) {
            mStars.add(new Shape(oval(dot[0], dot[1], dot[2], dot[2]), 0, color));
        }
    }

    private void addMoons() {
        mMoons.add(new Shape(oval(264, 91, 4.8f, 4.8f), 0, tone(4, 1)));
        mMoons.add(new Shape(parse("M261 87Q260 94 268 94A4.8 4.8 0 0 1 261 87Z", new Matrix()), 0,
                tone(6, 1)));
        mMoons.add(new Shape(oval(305, 39, 2.8f, 2.8f), 0, tone(5, 1)));
    }

    private void addBands() {
        float[][] edges = new float[BAND_EDGES.length][BAND_POINTS];
        for (int i = 0; i < edges.length; i++) {
            double phase = random() * 8;
            double height = .65 + random() * 1.45;
            for (int p = 0; p < BAND_POINTS; p++) {
                edges[i][p] = (float) flow(2 * p - 110, BAND_EDGES[i], phase, height);
            }
        }
        for (int i = 0; i < edges.length - 1; i++) {
            Path band = new Path();
            band.moveTo(-110, edges[i][0]);
            for (int p = 1; p < BAND_POINTS; p++) {
                band.lineTo(2 * p - 110, edges[i][p]);
            }
            for (int p = BAND_POINTS - 1; p >= 0; p--) {
                band.lineTo(2 * p - 110, edges[i + 1][p]);
            }
            band.close();
            mBands.add(new Shape(band, 0, tone(BAND_TONES.charAt(i) - '0', 1)));
        }
    }

    private void addStreaks() {
        for (int i = 0; i < 280; i++) {
            double y = -92 + random() * 184;
            double x = -110 + random() * 200;
            double end = x + 7 + random() * 48;
            double phase = random() * 12;
            double height = .45 + random() * 1.35;
            Path streak = new Path();
            streak.moveTo((float) x, (float) flow(x, y, phase, height));
            for (x += 1.8; x <= end; x += 1.8) {
                streak.lineTo((float) x, (float) flow(x, y, phase, height));
            }
            int tone = random() > .53 ? 0 : 7;
            addCloudLine(streak, .18 + random() * .8, .1 + random() * .28, tone);
        }
    }

    private void addSwirls() {
        for (int i = 0; i < 38; i++) {
            double x = -95 + random() * 190;
            double y = -80 + random() * 160;
            // Keeps the Great Red Spot free.
            if (Math.abs(x + 38) < 31 && Math.abs(y - 42) < 17) {
                continue;
            }
            double size = 1.3 + random() * 4.3;
            int direction = random() > .5 ? 1 : -1;
            double phase = random() * 6.28;
            Path swirl = new Path();
            for (int n = 0; n < 40; n++) {
                double t = n / 39.0;
                double angle = t * 8.6 * direction + phase;
                double length = size * (1 - t * .91);
                float px = (float) (x + Math.cos(angle) * length * 1.45);
                float py = (float) (y + Math.sin(angle) * length * .55);
                if (n == 0) {
                    swirl.moveTo(px, py);
                } else {
                    swirl.lineTo(px, py);
                }
            }
            int tone = random() > .3 ? 0 : 7;
            addCloudLine(swirl, .5 + random() * .7, .28 + random() * .45, tone);
        }
    }

    private void addCloudLine(Path path, double width, double opacity, int tone) {
        mClouds.add(new Shape(path, (float) width, tone(tone, (float) opacity)));
    }

    private void addRedSpot() {
        Matrix place = new Matrix();
        place.setRotate(4);
        place.postTranslate(-38, 42);
        addSpot("M-28 1C-26-11-8-17 8-14C25-12 32-4 27 5C21 15 2 18-15 13C-25 10-30 6-28 1Z",
                place, 0, tone(1, 1));
        float[][] ovals = {{25, 12, 3}, {22, 10.5f, 5}, {18, 8.5f, 7}, {13, 6, 8}};
        for (float[] oval : ovals) {
            Path path = oval(0, 0, oval[0], oval[1]);
            path.transform(place);
            mRedSpot.add(new Shape(path, 0, tone((int) oval[2], 1)));
        }
        addSpot("M-22 1C-20-9-5-11 8-8C23-5 22 5 8 8C-4 11-17 6-16 0C-15-6 2-7 9-3C17 2 6 6-3 4"
                + "C-9 3-9-1-3-2C2-3 5 0 1 1", place, 1.5f, tone(3, .8f));
        addSpot("M-31-3Q-26-15-7-16M-26 11Q-7 22 17 14M16-11Q29-7 29 2", place, 1.3f,
                tone(0, .85f));
    }

    private void addSpot(String data, Matrix place, float width, int color) {
        mRedSpot.add(new Shape(parse(data, place), width, color));
    }

    private void addRings(List<Shape> rings, boolean front) {
        // The front half goes below the planet's centre, the rear half above it.
        int half = front ? -180 : 180;
        for (float[] ring : RINGS) {
            Path path = new Path();
            arc(path, ring[1], 180, half);
            arc(path, ring[0], 0, -half);
            path.close();
            rings.add(new Shape(path, 0, tone((int) ring[2], ring[3])));
        }
        int count = front ? RINGLETS.length : REAR_RINGLETS;
        for (int i = 0; i < count; i++) {
            float[] ringlet = RINGLETS[i];
            Path path = new Path();
            arc(path, ringlet[0], 180, half);
            rings.add(new Shape(path, ringlet[2], tone((int) ringlet[1], ringlet[3])));
        }
    }

    private static void arc(Path path, float radius, float start, float sweep) {
        float height = radius * RING_FLATTENING;
        path.arcTo(-radius, -height, radius, height, start, sweep, false);
    }

    private void addDust() {
        for (int i = 0; i < 550; i++) {
            double angle = random() * Math.PI * 2;
            double distance = 118 + random() * 52;
            double y = Math.sin(angle) * distance * RING_FLATTENING + (random() - .5) * 2.6;
            float radius = (float) (.14 + random() * .5);
            int tone = random() > .5 ? 6 : 1;
            float opacity = (float) (.2 + random() * .6);
            (y >= 0 ? mFrontDust : mRearDust).add(new Dot((float) (Math.cos(angle) * distance),
                    (float) y, radius, tone(tone, opacity)));
        }
    }

    /** The height of a cloud band at x: bent by the globe, wavy, and pushed aside by the spot. */
    private static double flow(double x, double y, double phase, double height) {
        double spotX = (x + 38) / 30;
        double spotY = (y - 42) / 20;
        return y - y * .09 * (x / 100) * (x / 100)
                + height * (Math.sin(x * .065 + phase) + .48 * Math.sin(x * .15 + phase * 2.3)
                        + .19 * Math.sin(x * .32 + phase * .7))
                + (y < 42 ? -6 : 6) * Math.exp(-(spotX * spotX + spotY * spotY));
    }

    private double random() {
        mSeed = (mSeed * 1664525 + 1013904223) & 0xFFFFFFFFL;
        return mSeed / 4294967296.0;
    }

    private int tone(int index, float opacity) {
        return alpha(mColors[index], opacity);
    }

    private static int alpha(int color, float opacity) {
        return (color & 0xFFFFFF) | Math.round(opacity * 255) << 24;
    }

    private static Path oval(float x, float y, float radiusX, float radiusY) {
        Path path = new Path();
        path.addOval(x - radiusX, y - radiusY, x + radiusX, y + radiusY, Path.Direction.CW);
        return path;
    }

    private static Path parse(String data, Matrix place) {
        Path path = PathParser.createPathFromPathData(data);
        path.transform(place);
        return path;
    }
}
