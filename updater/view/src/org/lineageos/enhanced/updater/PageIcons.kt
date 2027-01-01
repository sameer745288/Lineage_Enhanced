/*
 * SPDX-FileCopyrightText: 2027 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.updater

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Line icons of the page. */
internal object PageIcons {
    val Back = icon("M20 12H4m7-7-7 7 7 7", 2f, mirrored = true)
    val Preferences = icon(
        "M3 7h3m5 0h10M3 17h10m5 0h3M6 7a2.5 2.5 0 1 0 5 0 2.5 2.5 0 1 0-5 0" +
            "M13 17a2.5 2.5 0 1 0 5 0 2.5 2.5 0 1 0-5 0", 1.9f)
    val Changes = icon("M3 5.5V10h4.5M3.4 9.5A9 9 0 1 1 4.6 17M12 7.3V12l3.5 2.2")
    val Report = icon(
        "M6.5 3.5h11a4 4 0 0 1 4 4v6a4 4 0 0 1-4 4H10L5 21v-3.8a4 4 0 0 1-2.5-3.7v-6" +
            "a4 4 0 0 1 4-4ZM12 7v4m0 3v.05")
    val Check = icon("M20.5 12a8.5 8.5 0 1 1-2.6-6.1L20.5 8.5M20.5 3.8v4.7h-4.7")
    private const val FOLDER = "M5 4.5h3.2q1 0 1.7.7l1.6 1.6h7.6a2.9 2.9 0 0 1 2.9 2.9v7.4" +
        "a2.9 2.9 0 0 1-2.9 2.9H4.9A2.9 2.9 0 0 1 2 17.1V7.5a3 3 0 0 1 3-3Z"
    val File = icon(FOLDER + "M12 16.7v-6.5m-3 3 3-3 3 3")
    val Export = icon(FOLDER + "M12 10.2v6.5m-3-3 3 3 3-3")
    val Delete = icon(
        "M3.5 6h17M9 6V4a1 1 0 0 1 1-1h4a1 1 0 0 1 1 1v2M6 6l1 13a2 2 0 0 0 2 2h6a2 2 0 0 0 2-2" +
            "l1-13M10 10.5v6m4-6v6")
    val Builds = icon("M4 8l8-4 8 4-8 4zM4 12l8 4 8-4m-16 4 8 4 8-4")
    val Chevron = icon("m9 5 7 7-7 7", 2f, mirrored = true)
    val Open = icon("M6 18 18 6M8 6h10v10", 2f, mirrored = true)

    private fun icon(path: String, width: Float = 1.8f, mirrored: Boolean = false) =
        ImageVector.Builder(
            defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f,
            viewportHeight = 24f, autoMirror = mirrored,
        ).addPath(
            pathData = addPathNodes(path),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = width,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ).build()
}
