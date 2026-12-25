/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.livebar

import android.content.Context
import android.view.View
import android.view.ViewGroup
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.constraintlayout.widget.ConstraintSet
import androidx.constraintlayout.widget.ConstraintSet.BOTTOM
import androidx.constraintlayout.widget.ConstraintSet.END
import androidx.constraintlayout.widget.ConstraintSet.MATCH_CONSTRAINT
import androidx.constraintlayout.widget.ConstraintSet.PARENT_ID
import androidx.constraintlayout.widget.ConstraintSet.START
import androidx.constraintlayout.widget.ConstraintSet.TOP
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.android.systemui.keyguard.domain.interactor.KeyguardBlueprintInteractor
import com.android.systemui.keyguard.shared.model.KeyguardSection
import com.android.systemui.lifecycle.repeatWhenAttached
import com.android.systemui.res.R as SysUIR
import com.android.systemui.shade.ShadeDisplayAware
import dagger.Lazy
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.DisposableHandle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import org.lineageos.enhanced.livebar.LiveBarDefaults
import org.lineageos.enhanced.livebar.R

/**
 * Three views: one keeps the place of the pill free above the lock icon, where the notifications
 * end, one over the whole lock screen draws the bar, because an open card needs more room, and one
 * behind everything blurs the wallpaper meanwhile.
 *
 * The line of text that Android may have above the lock icon moves below it.
 */
class EnhancedLiveBarSection
@Inject
constructor(
    @ShadeDisplayAware private val context: Context,
    private val controller: EnhancedLiveBarController,
    private val viewModel: LiveBarViewModel,
    private val blueprintInteractor: Lazy<KeyguardBlueprintInteractor>,
) : KeyguardSection() {

    private var binding: DisposableHandle? = null

    override fun addViews(constraintLayout: ConstraintLayout) {
        if (!controller.isAvailable) return
        val place = View(context).apply { id = PLACE }
        val backdrop = LiveBarBackdrop(context, viewModel).apply { id = BACKDROP }
        val bar = LiveBarView(context, controller, viewModel, backdrop).apply { id = BAR }
        place.addOnLayoutChangeListener { _, _, _, _, bottom, _, _, _, _ ->
            bar.barBottom = bottom
        }
        // Below everything that is there already.
        constraintLayout.addView(backdrop, 0)
        constraintLayout.addView(place)
        constraintLayout.addView(bar)
    }

    override fun bindData(constraintLayout: ConstraintLayout) {
        if (!controller.isAvailable) return
        controller.attach(constraintLayout.rootView as ViewGroup)
        binding?.dispose()
        binding =
            constraintLayout.requireViewById<View>(BAR).repeatWhenAttached {
                repeatOnLifecycle(Lifecycle.State.CREATED) {
                    // The place of the pill is only taken while the bar is in use.
                    controller.active
                        .map { it != null }
                        .distinctUntilChanged()
                        .drop(1)
                        .collect { blueprintInteractor.get().refreshBlueprint() }
                }
            }
    }

    override fun applyConstraints(constraintSet: ConstraintSet) {
        if (!controller.isAvailable) return
        val isActive = controller.active.value != null
        val pill = LiveBarDefaults.PillHeight + LiveBarDefaults.StackHeight
        val density = context.resources.displayMetrics.density
        // Zero would mean as much as there is.
        val height = if (isActive) (pill.value * density).roundToInt() else 1
        val margin = if (isActive) (SENSOR_MARGIN_DP * density).roundToInt() else 0
        constraintSet.apply {
            constrainWidth(PLACE, MATCH_CONSTRAINT)
            constrainHeight(PLACE, height)
            connect(PLACE, START, PARENT_ID, START)
            connect(PLACE, END, PARENT_ID, END)
            connect(PLACE, BOTTOM, SysUIR.id.device_entry_icon_view, TOP, margin)

            if (isActive) {
                // Its own section came before this one.
                connect(TEXT, TOP, SysUIR.id.device_entry_icon_view, BOTTOM, 0)
                connect(TEXT, BOTTOM, PARENT_ID, BOTTOM, 0)
            } else {
                clear(TEXT, TOP)
            }

            for (id in listOf(BACKDROP, BAR)) {
                constrainWidth(id, MATCH_CONSTRAINT)
                constrainHeight(id, MATCH_CONSTRAINT)
                connect(id, START, PARENT_ID, START)
                connect(id, END, PARENT_ID, END)
                connect(id, TOP, PARENT_ID, TOP)
                connect(id, BOTTOM, PARENT_ID, BOTTOM)
            }
        }
    }

    override fun removeViews(constraintLayout: ConstraintLayout) {
        binding?.dispose()
        binding = null
        listOf(BACKDROP, PLACE, BAR).forEach { id ->
            constraintLayout.findViewById<View>(id)?.let { constraintLayout.removeView(it) }
        }
    }

    companion object {
        /** Between the bar and the fingerprint sensor. */
        const val SENSOR_MARGIN_DP = 12f
        private val PLACE = SysUIR.id.ambient_indication_container
        private val TEXT = SysUIR.id.keyguard_indication_area
        private val BAR = R.id.enhanced_live_bar
        private val BACKDROP = R.id.enhanced_live_bar_backdrop
    }
}
