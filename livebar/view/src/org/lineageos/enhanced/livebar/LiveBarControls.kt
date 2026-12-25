/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.livebar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp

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
    // A torch often only has to go off quickly. The others ask for a look at the open card.
    val isTorch = card.kind == ControlCard.Kind.Torch || card.kind == ControlCard.Kind.GlyphTorch
    if (isTorch && card.onStop != null) {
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
            // The torch itself is drawn below.
            if (card.level == null) {
                IconCircle(card.icon, 48.dp)
                Spacer(Modifier.width(16.dp))
            }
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
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().requiredHeight(TorchHeight), Alignment.Center) {
                LocalTorch.current(it)
            }
        }
    }
}

/** Draws the torch and its light, which is the slider for the brightness. */
internal val LocalTorch = staticCompositionLocalOf<@Composable (ControlLevel) -> Unit> { {} }

/** The light, the torch and the gap between them. */
private val TorchHeight = 192.dp
