/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.livebar

import com.android.systemui.classifier.Classifier
import com.android.systemui.plugins.FalsingManager
import javax.inject.Inject

/** Keeps touches in a pocket from doing anything outside of the bar. */
class LiveBarTouches @Inject constructor(private val falsingManager: FalsingManager) {
    /** Whether a swipe that clears a notification was only a touch in a pocket. */
    fun isFalseSwipe() = falsingManager.isFalseTouch(Classifier.NOTIFICATION_DISMISS)

    fun guard(action: () -> Unit): () -> Unit = {
        if (!falsingManager.isFalseTap(FalsingManager.LOW_PENALTY)) action()
    }
}
