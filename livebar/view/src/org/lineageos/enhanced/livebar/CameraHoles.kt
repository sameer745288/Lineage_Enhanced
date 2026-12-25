/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.livebar

import android.graphics.RectF
import android.view.Display
import android.view.Surface
import kotlin.math.abs

/**
 * The bounds of the camera in the pixels of the screen. Only a hole in the middle of the upper
 * edge, and only while that edge is up.
 */
fun Display.findCameraHole(density: Float): RectF? {
    val path = takeIf { it.rotation == Surface.ROTATION_0 }?.cutout?.cutoutPath ?: return null
    val hole = RectF().also { path.computeBounds(it, true) }
    val isInMiddle = abs(hole.centerX() - mode.physicalWidth / 2f) < MAX_OFF_CENTER_DP * density
    val isHole = !hole.isEmpty && hole.width() < MAX_HOLE_DP * density && hole.top > 0
    return hole.takeIf { isInMiddle && isHole }
}

private const val MAX_OFF_CENTER_DP = 12f
private const val MAX_HOLE_DP = 48f
