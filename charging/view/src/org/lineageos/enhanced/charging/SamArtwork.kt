/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.charging

import android.content.res.Resources
import android.graphics.ImageDecoder
import android.graphics.drawable.Drawable

/** Decodes SAM. Every presentation needs its own drawable, so nothing is kept. */
object SamArtwork {
    /** Plays once. Takes a few frames to decode, so SystemUI calls it in the background. */
    fun animated(resources: Resources): Drawable = decode(resources, R.drawable.sam_character)

    /** The last frame, for previews at rest and when animations are turned off. */
    fun still(resources: Resources): Drawable = decode(resources, R.drawable.sam_character_still)

    private fun decode(resources: Resources, id: Int): Drawable =
        ImageDecoder.decodeDrawable(ImageDecoder.createSource(resources, id))
}
