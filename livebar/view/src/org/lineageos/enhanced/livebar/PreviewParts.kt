/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.livebar

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext

/** Of the box with the preview on a settings page. */
internal const val CLOSE_UP_CORNER_DP = 28f

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PreviewTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    MaterialTheme(
        colorScheme =
            if (isSystemInDarkTheme()) dynamicDarkColorScheme(context)
            else dynamicLightColorScheme(context),
        motionScheme = MotionScheme.expressive(),
        content = content,
    )
}

/** Without a [wallpaper] it has the colors of the theme. */
@Composable
internal fun PreviewWallpaper(wallpaper: Bitmap?, modifier: Modifier) {
    val image = remember(wallpaper) { wallpaper?.asImageBitmap() }
    if (image != null) {
        Image(image, contentDescription = null, modifier, contentScale = ContentScale.Crop)
    } else {
        val scheme = MaterialTheme.colorScheme
        Box(
            modifier.background(
                Brush.linearGradient(listOf(scheme.primaryContainer, scheme.tertiaryContainer))
            )
        )
    }
}
