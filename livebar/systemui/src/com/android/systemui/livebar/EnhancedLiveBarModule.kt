/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.livebar

import com.android.systemui.CoreStartable
import com.android.systemui.keyguard.shared.model.KeyguardSection
import com.android.systemui.keyguard.ui.view.layout.sections.KeyguardSectionsModule.Companion.KEYGUARD_AMBIENT_INDICATION_AREA_SECTION
import dagger.Binds
import dagger.Module
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap
import javax.inject.Named

@Module
interface EnhancedLiveBarModule {
    @Binds
    @IntoMap
    @ClassKey(EnhancedLiveBarController::class)
    fun bindEnhancedLiveBar(controller: EnhancedLiveBarController): CoreStartable

    @Binds
    @IntoMap
    @ClassKey(LiveIslandController::class)
    fun bindLiveIsland(controller: LiveIslandController): CoreStartable

    /** The place above the lock icon that Android keeps free for such things. */
    @Binds
    @Named(KEYGUARD_AMBIENT_INDICATION_AREA_SECTION)
    fun bindEnhancedLiveBarSection(section: EnhancedLiveBarSection): KeyguardSection
}
