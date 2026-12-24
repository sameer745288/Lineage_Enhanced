/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.livebar

import android.content.Context
import android.os.RemoteException
import android.os.SystemClock
import android.text.format.Formatter
import com.android.internal.app.IBatteryStats
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dagger.qualifiers.Background
import com.android.systemui.statusbar.policy.BatteryController
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import org.lineageos.enhanced.livebar.ChargingCard

class LiveBarBattery
@Inject
constructor(
    @Application private val context: Context,
    @Background private val backgroundDispatcher: CoroutineDispatcher,
    private val batteryController: BatteryController,
    private val batteryStats: IBatteryStats,
) {
    private data class Battery(val level: Int, val charges: Boolean, val connectedAt: Long)

    val card: Flow<ChargingCard?> =
        callbackFlow {
                var wasPluggedIn: Boolean? = null
                var connectedAt = 0L
                val callback =
                    object : BatteryController.BatteryStateChangeCallback {
                        override fun onBatteryLevelChanged(
                            level: Int,
                            pluggedIn: Boolean,
                            charging: Boolean,
                        ) {
                            // The first report is how it was before.
                            if (!pluggedIn) connectedAt = 0L
                            else if (wasPluggedIn == false) {
                                connectedAt = SystemClock.elapsedRealtime()
                            }
                            wasPluggedIn = pluggedIn
                            val charges = pluggedIn && (charging || level >= 100)
                            trySend(Battery(level, charges, connectedAt))
                        }
                    }
                // Reports the current state at once.
                batteryController.addCallback(callback)
                awaitClose { batteryController.removeCallback(callback) }
            }
            .conflate()
            .map {
                if (it.charges) ChargingCard(it.level, timeLeft(it.level), it.connectedAt) else null
            }
            .distinctUntilChanged()
            .flowOn(backgroundDispatcher)

    private fun timeLeft(level: Int): String? {
        if (level >= 100) return null
        val millis =
            try {
                batteryStats.computeChargeTimeRemaining()
            } catch (e: RemoteException) {
                -1L
            }
        return if (millis > 0) {
            Formatter.formatShortElapsedTimeRoundingUpToMinutes(context, millis)
        } else {
            null
        }
    }
}
