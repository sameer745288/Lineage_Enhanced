/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.livebar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Composable
internal fun RowScope.ControlPill(card: ControlCard) {
    IconCircle(card.icon, 36.dp)
    Spacer(Modifier.width(10.dp))
    BigAndSmall(
        card.time ?: card.title,
        if (card.time != null) card.title else card.text,
        short = card.time != null,
        Modifier.weight(1f).padding(end = 8.dp),
    )
    // The torch often only has to go off quickly. The others ask for a look at the open card.
    if (card.kind == ControlCard.Kind.Torch && card.onStop != null) {
        PlainButton(R.drawable.livebar_off, card.kind.stopLabel, card.onStop, DpSize(42.dp, 42.dp))
    }
}

@Composable
internal fun WideControl(card: ControlCard, clicks: Modifier) {
    val type = MaterialTheme.typography
    Column(
        Modifier.fillMaxSize().then(clicks).padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconCircle(card.icon, 48.dp)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Line(card.title, type.titleMediumEmphasized)
                if (card.text.isNotEmpty()) {
                    Line(card.text, type.bodyMedium, color = LocalCardColors.current.softText)
                }
            }
            Spacer(Modifier.width(12.dp))
            card.time?.let { Line(it, type.headlineSmallEmphasized) }
            card.onStop?.let { TonalButton(card.kind.stopLabel, it, Modifier.height(40.dp)) }
        }
        card.level?.let {
            Spacer(Modifier.height(12.dp))
            LevelSlider(it)
        }
    }
}

@Composable
private fun LevelSlider(level: ControlLevel) {
    val colors = LocalCardColors.current
    val haptics = LocalHapticFeedback.current
    var isHeld by remember { mutableStateOf(false) }
    // The place of the finger, or 0. The phone follows a little later.
    var held by remember { mutableIntStateOf(0) }
    LaunchedEffect(level.value, isHeld) { if (!isHeld) held = 0 }
    val shown = if (held > 0) held else level.value
    val label = stringResource(R.string.livebar_brightness)
    Slider(
        value = shown.toFloat(),
        onValueChange = {
            val value = it.roundToInt()
            isHeld = true
            if (value != shown) {
                held = value
                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                level.onChange(value)
            }
        },
        onValueChangeFinished = {
            if (held > 0) level.onChanged(held)
            isHeld = false
        },
        valueRange = 1f..level.max.toFloat(),
        // Many small steps feel like none.
        steps = if (level.max in 3..MAX_STEPS) level.max - 2 else 0,
        colors =
            SliderDefaults.colors(
                thumbColor = colors.accent,
                activeTrackColor = colors.accent,
                activeTickColor = colors.onAccent,
                inactiveTrackColor = colors.tonal,
                inactiveTickColor = colors.accent,
            ),
        modifier = Modifier.fillMaxWidth().height(40.dp).semantics { contentDescription = label },
    )
}

private const val MAX_STEPS = 10
