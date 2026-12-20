/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.charging

import com.android.systemui.CoreStartable
import dagger.Binds
import dagger.Module
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
interface EnhancedChargingModule {
    @Binds
    @IntoMap
    @ClassKey(EnhancedChargingController::class)
    fun bindEnhancedCharging(controller: EnhancedChargingController): CoreStartable
}
