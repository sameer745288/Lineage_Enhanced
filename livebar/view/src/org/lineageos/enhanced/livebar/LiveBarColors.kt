/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.livebar

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * The colors that the media player of Android takes from a cover: onSurface, primaryFixed and
 * onPrimaryFixed of its light Material scheme.
 */
@Immutable
data class MediaColors(val background: Color, val primary: Color, val onPrimary: Color)

/**
 * The colors of Android for surfaces with a blur behind them, as in the notification shade and
 * Quick Settings: surfaceEffect1 for the surface and surfaceEffect3 for what is on it.
 */
@Immutable
data class LiveBarGlass(val surface: Color, val tonal: Color)

/** Null while nothing is blurred. */
internal val LocalLiveBarGlass = staticCompositionLocalOf<LiveBarGlass?> { null }

/** The Material roles that a card uses. */
@Immutable
internal data class CardColors(
    val surface: Color,
    /** Lets the blur behind it shine through. The same as [surface] without a blur. */
    val glass: Color,
    val text: Color,
    val softText: Color,
    val accent: Color,
    val onAccent: Color,
    val tonal: Color,
    val onTonal: Color,
    /** For its edge while it is behind another card. */
    val edge: Color,
)

internal val LocalCardColors = staticCompositionLocalOf<CardColors> { error("Outside of a card") }

@Composable
internal fun LiveBarCard.colors(): CardColors {
    if (LocalOnIsland.current) return islandColors()
    val glass = LocalLiveBarGlass.current
    val media = (this as? MusicCard)?.colors
    if (media != null) {
        return CardColors(
            surface = media.background,
            glass = if (glass != null) media.background.copy(alpha = MEDIA_GLASS) else media.background,
            text = Color.White,
            softText = Color.White.copy(alpha = 0.78f),
            accent = media.primary,
            onAccent = media.onPrimary,
            tonal = media.primary.copy(alpha = 0.18f),
            onTonal = media.primary,
            edge = media.primary,
        )
    }
    val scheme = MaterialTheme.colorScheme
    return CardColors(
        surface = scheme.surfaceContainerHigh,
        glass = glass?.surface ?: scheme.surfaceContainerHigh,
        text = scheme.onSurface,
        // onSurfaceVariant is too faint on glass over a bright wallpaper.
        softText = if (glass != null) scheme.onSurface.copy(alpha = 0.85f) else scheme.onSurfaceVariant,
        accent = scheme.primary,
        onAccent = scheme.onPrimary,
        tonal = glass?.tonal ?: scheme.secondaryContainer,
        onTonal = if (glass != null) scheme.onSurface else scheme.onSecondaryContainer,
        edge = scheme.secondary,
    )
}

/** Less than the others let through, because its text is always white. */
private const val MEDIA_GLASS = 0.7f
