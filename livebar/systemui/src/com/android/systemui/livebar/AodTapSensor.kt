/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.livebar

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.TriggerEvent
import android.hardware.TriggerEventListener
import android.hardware.display.AmbientDisplayConfiguration
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dagger.qualifiers.Main
import com.android.systemui.util.sensors.ProximityCheck
import java.util.concurrent.Executor
import javax.inject.Inject
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/**
 * Taps while the always-on display is on. The touchscreen sleeps then and only its tap sensor, the
 * one behind "Tap to check phone", still reports something.
 */
class AodTapSensor
@Inject
constructor(
    @Application private val context: Context,
    @Main private val mainExecutor: Executor,
    private val sensorManager: SensorManager,
    private val proximityCheck: ProximityCheck,
) {
    private val sensor: Sensor? by lazy {
        val types = AmbientDisplayConfiguration(context).tapSensorTypeMapping().toSet() - ""
        sensorManager.getSensorList(Sensor.TYPE_ALL).firstOrNull { it.stringType in types }
    }

    /**
     * The place of every tap in pixels, or null for a sensor that does not know it. Taps in a
     * pocket are left out. The sensor only runs while this is collected.
     */
    val taps: Flow<Pair<Float, Float>?> = callbackFlow {
        val sensor = sensor
        var listener: TriggerEventListener? = null

        fun arm() {
            listener =
                object : TriggerEventListener() {
                    override fun onTrigger(event: TriggerEvent) {
                        val x = event.values.getOrElse(0) { 0f }
                        val y = event.values.getOrElse(1) { 0f }
                        mainExecutor.execute {
                            proximityCheck.check(PROXIMITY_TIMEOUT_MS) { near ->
                                if (near != true) trySend(if (x == 0f && y == 0f) null else x to y)
                            }
                            // It reports one tap and then turns itself off.
                            if (listener != null) arm()
                        }
                    }
                }
            sensorManager.requestTriggerSensor(listener, sensor)
        }

        if (sensor != null) arm()
        awaitClose {
            listener?.let { sensorManager.cancelTriggerSensor(it, sensor) }
            listener = null
        }
    }

    private companion object {
        const val PROXIMITY_TIMEOUT_MS = 500L
    }
}
