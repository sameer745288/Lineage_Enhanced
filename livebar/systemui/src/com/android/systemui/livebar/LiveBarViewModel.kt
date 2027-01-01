/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.livebar

import com.android.systemui.haptics.slider.compose.ui.SliderHapticsViewModel
import com.android.systemui.keyguard.domain.interactor.KeyguardTransitionInteractor
import com.android.systemui.keyguard.shared.model.KeyguardState
import com.android.systemui.keyguard.ui.viewmodel.AodBurnInViewModel
import com.android.systemui.keyguard.ui.viewmodel.KeyguardQuickAffordancesCombinedViewModel
import com.android.systemui.statusbar.BlurUtils
import com.android.systemui.window.domain.interactor.WindowRootViewBlurInteractor
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

/** When the bar can be seen. */
class LiveBarViewModel
@Inject
constructor(
    shortcuts: KeyguardQuickAffordancesCombinedViewModel,
    transitionInteractor: KeyguardTransitionInteractor,
    burnIn: AodBurnInViewModel,
    blurInteractor: WindowRootViewBlurInteractor,
    private val blurUtils: BlurUtils,
    val sliderHaptics: SliderHapticsViewModel.Factory,
) {
    /** Comes and goes with the shortcuts in the corners. */
    val lockScreenAlpha = shortcuts.transitionAlpha

    /** Without the always-on display, the screen is only on there for a new notification. */
    val aodAlpha =
        combine(
            transitionInteractor.transitionValue(KeyguardState.AOD).onStart { emit(0f) },
            transitionInteractor.transitionValue(KeyguardState.DOZING).onStart { emit(0f) },
        ) { aod, dozing ->
            aod + dozing
        }

    /** Together with [aodAlpha], this is 1 on the way from one to the other. */
    val lockScreenPart =
        transitionInteractor.transitionValue(KeyguardState.LOCKSCREEN).onStart { emit(0f) }

    /** Whether the lock screen is there or on its way. */
    val isWaking =
        transitionInteractor.startedKeyguardTransitionStep
            .map { it.to != KeyguardState.AOD && it.to != KeyguardState.DOZING }
            .distinctUntilChanged()

    /** Moves a little every minute on the always-on display. */
    val burnInMovement = burnIn.movement

    /**
     * The same as for the shade and Quick Settings: off with "Reduce blur effects", in Battery
     * Saver and on devices without blur.
     */
    val blurs = blurInteractor.isBlurCurrentlySupported

    /** How strong the shade blurs when it is open to this [fraction]. */
    fun shadeBlurRadius(fraction: Float) = blurUtils.blurRadiusOfRatio(fraction).roundToInt()
}
