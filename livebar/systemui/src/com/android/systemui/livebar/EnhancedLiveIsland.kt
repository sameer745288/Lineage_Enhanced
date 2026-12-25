/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.livebar

import android.view.View
import com.android.systemui.statusbar.chips.call.ui.viewmodel.CallChipViewModel
import com.android.systemui.statusbar.chips.casttootherdevice.ui.viewmodel.CastToOtherDeviceChipViewModel
import com.android.systemui.statusbar.chips.screenrecord.ui.viewmodel.ScreenRecordChipViewModel
import com.android.systemui.statusbar.chips.ui.model.MultipleOngoingActivityChipsModel
import com.android.systemui.statusbar.chips.ui.model.OngoingActivityChipModel
import java.lang.ref.WeakReference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine

/** What the patches of the status bar ask. Without the island everything stays as in Android. */
object EnhancedLiveIsland {

    /** The kinds of chips that the island shows instead of the status bar. */
    data class Replaced(
        val calls: Boolean = false,
        val live: Boolean = false,
        val recording: Boolean = false,
    )

    val replaced = MutableStateFlow(Replaced())

    private var gap: WeakReference<View>? = null
    private var stockWidth = 0
    private var islandWidth = 0

    /** Main thread. The width of [space], which keeps the icons away from the camera. */
    @JvmStatic
    fun widthOfGap(space: View, stock: Int): Int {
        gap = WeakReference(space)
        stockWidth = stock
        return maxOf(stock, islandWidth)
    }

    /** Main thread. Lets the icons of the status bar make room for an island of this [width]. */
    fun makeRoom(width: Int) {
        if (width == islandWidth) return
        islandWidth = width
        val space = gap?.get() ?: return
        // Without a camera in the middle the status bar has no gap.
        if (space.visibility != View.VISIBLE) return
        space.layoutParams = space.layoutParams.apply { this.width = maxOf(stockWidth, islandWidth) }
    }

    /** Main thread. An open card lies over the icons, which would look out at its round corners. */
    fun showIcons(isShown: Boolean) {
        val icons = gap?.get()?.parent as? View ?: return
        icons
            .animate()
            .alpha(if (isShown) 1f else 0f)
            .setDuration(if (isShown) SHOW_ICONS_MS else HIDE_ICONS_MS)
    }

    /** Without the chips of what is on the island. */
    fun withoutIslandChips(
        chips: Flow<MultipleOngoingActivityChipsModel>
    ): Flow<MultipleOngoingActivityChipsModel> =
        combine(chips, replaced) { all, replaced ->
            if (replaced == Replaced()) all
            else {
                all.copy(
                    active = all.active.filterNot { it.isReplaced(replaced) },
                    overflow = all.overflow.filterNot { it.isReplaced(replaced) },
                )
            }
        }

    private fun OngoingActivityChipModel.Active.isReplaced(replaced: Replaced) =
        when {
            key == ScreenRecordChipViewModel.KEY || key == CastToOtherDeviceChipViewModel.KEY ->
                replaced.recording
            // Sharing the screen with an app keeps its chip: the island has nothing for it.
            key.startsWith(CallChipViewModel.KEY_PREFIX) -> replaced.calls
            notificationKey != null -> replaced.live
            else -> false
        }

    private const val HIDE_ICONS_MS = 100L
    private const val SHOW_ICONS_MS = 250L
}
