/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.livebar

import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Bundle
import android.util.Log
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dagger.qualifiers.Background
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * The lights on the back of the phone as a torch. AsteroidsParts controls them and says when that
 * changes. On a phone without it, or with an older version, the torch is always off.
 */
@SysUISingleton
class LiveBarGlyphTorch
@Inject
constructor(
    @Application private val context: Context,
    @Background private val scope: CoroutineScope,
    @Background private val backgroundDispatcher: CoroutineDispatcher,
) {
    enum class State {
        Off,
        On,
        /** Such as while a call uses the lights. */
        Paused,
    }

    val state: Flow<State> =
        callbackFlow {
                val observer =
                    object : ContentObserver(null) {
                        override fun onChange(selfChange: Boolean) {
                            trySend(Unit)
                        }
                    }
                val resolver = context.contentResolver
                val isThere =
                    try {
                        resolver.registerContentObserver(STATE, false, observer)
                        true
                    } catch (_: SecurityException) {
                        // Android's answer when nobody provides it.
                        false
                    }
                trySend(Unit)
                awaitClose { if (isThere) resolver.unregisterContentObserver(observer) }
            }
            .conflate()
            .map { read() }
            .distinctUntilChanged()
            .flowOn(backgroundDispatcher)

    fun turnOff() {
        scope.launch(backgroundDispatcher) { call("off") }
    }

    fun settings(): Intent = Intent().setClassName(PACKAGE, "$PACKAGE.GlyphTilePreferences")

    private fun read(): State {
        val state = call("state")
        return when {
            state == null || !state.getBoolean("on") -> State.Off
            state.getBoolean("paused") -> State.Paused
            else -> State.On
        }
    }

    private fun call(method: String): Bundle? =
        try {
            // Unstable, so that a crash over there stays there.
            context.contentResolver.acquireUnstableContentProviderClient(STATE)?.use {
                it.call(method, null, null)
            }
        } catch (e: Exception) {
            Log.w(TAG, "No answer to $method", e)
            null
        }

    private companion object {
        const val TAG = "LiveBarGlyphTorch"
        const val PACKAGE = "dev.sam.asteroidsparts"
        val STATE: Uri = Uri.parse("content://$PACKAGE.glyphtorch/state")
    }
}
