/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.livebar

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import com.android.systemui.flashlight.ui.composable.VerticalFlashlightSlider
import com.android.systemui.haptics.slider.compose.ui.SliderHapticsViewModel
import org.lineageos.enhanced.livebar.ControlLevel

/** The same torch as in Quick Settings: a finger on its light changes the brightness. */
@Composable
internal fun LiveBarTorch(level: ControlLevel, haptics: SliderHapticsViewModel.Factory) {
    val colors = MaterialTheme.colorScheme
    VerticalFlashlightSlider(
        valueRange = 0..level.max,
        onValueChange = level.onChange,
        onValueChangeFinished = level.onChanged,
        isEnabled = true,
        levelValue = level.value,
        hapticsViewModelFactory = haptics,
        colors =
            SliderDefaults.colors(
                thumbColor = colors.primary,
                activeTrackColor = colors.primary,
                inactiveTrackColor = colors.onSurfaceVariant,
            ),
    )
}
