/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.volume.enhanced

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.android.compose.animation.scene.ElementKey

/** What Quick Settings and the volume dialog of Android know of the slider. */
object EnhancedVolume {

    /** Lets the slider move along when Quick Settings expands, like the brightness slider. */
    val Element = ElementKey("EnhancedVolumeSlider")

    /** Null in builds without the slider, which leaves everything as it is. */
    internal var controller by mutableStateOf<EnhancedVolumeController?>(null)

    /** Notifications cover Quick Settings from here on when the user scrolls them. */
    internal var notificationsTop by mutableIntStateOf(Int.MAX_VALUE)
        private set

    /** Whether the slider belongs above or below the tiles, in the small or expanded view. */
    fun isAt(top: Boolean, expanded: Boolean): Boolean =
        controller?.options?.isAt(top, expanded) == true

    /** [isShown] is whether Quick Settings can be seen. */
    @Composable
    fun Slider(isShown: () -> Boolean) {
        controller?.let { VolumeSlider(it, isShown) }
    }

    fun onNotificationsMoved(areVisible: Boolean, top: Int) {
        notificationsTop = if (areVisible) top else Int.MAX_VALUE
    }

    /** Whether the dialog stays away, because the slider shows the same change. */
    fun replacesDialog(reason: Int): Boolean = controller?.replacesDialog(reason) == true

    /** Returns whether any volume control can be seen, which Android wants to know. */
    fun onDialogVisible(isVisible: Boolean): Boolean =
        controller?.onDialogVisible(isVisible) ?: isVisible
}
