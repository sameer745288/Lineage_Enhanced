/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.livebar

import android.app.WallpaperColors
import android.content.Context
import android.content.theming.ThemeStyle
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.os.UserHandle
import android.util.Log
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dagger.qualifiers.Background
import com.android.systemui.media.controls.domain.pipeline.MediaDataManager
import com.android.systemui.media.controls.shared.model.MediaAction as SystemMediaAction
import com.android.systemui.media.controls.shared.model.MediaData
import com.android.systemui.media.controls.util.MediaControllerFactory
import com.android.systemui.media.dialog.MediaOutputDialogManager
import com.android.systemui.monet.ColorScheme
import com.android.systemui.plugins.ActivityStarter
import dagger.Lazy
import javax.inject.Inject
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import org.lineageos.enhanced.livebar.MediaAction
import org.lineageos.enhanced.livebar.MediaColors
import org.lineageos.enhanced.livebar.MusicCard
import org.lineageos.enhanced.livebar.PlaybackPosition

/** The player that the media controls of Android would show first, as a card. */
@SysUISingleton
class LiveBarMusic
@Inject
constructor(
    @Application private val context: Context,
    @Background private val backgroundDispatcher: CoroutineDispatcher,
    private val mediaDataManager: MediaDataManager,
    private val controllerFactory: MediaControllerFactory,
    private val outputDialogManager: Lazy<MediaOutputDialogManager>,
    private val activityStarter: Lazy<ActivityStarter>,
    private val touches: LiveBarTouches,
) {
    private data class Player(val key: String, val data: MediaData)

    private data class Look(val artwork: ImageBitmap?, val colors: MediaColors?, val icon: Bitmap?)

    private data class Playback(val state: PlaybackState?, val duration: Long)

    private val players = MutableStateFlow<Map<String, MediaData>>(emptyMap())

    // The same cover comes again with every change of the player.
    private var lastCover: Icon? = null
    private var lastPackage: String? = null
    private var lastLook = Look(null, null, null)

    private val listener =
        object : MediaDataManager.Listener {
            override fun onMediaDataLoaded(
                key: String,
                oldKey: String?,
                data: MediaData,
                immediately: Boolean,
            ) {
                players.value =
                    (if (oldKey != null) players.value - oldKey else players.value) + (key to data)
            }

            override fun onMediaDataRemoved(key: String, userInitiated: Boolean) {
                players.value = players.value - key
            }
        }

    /** Main thread. Listens from then on, because it is not told about players that exist. */
    fun start() = mediaDataManager.addListener(listener)

    val card: Flow<MusicCard?> =
        players
            .map { all ->
                all.entries
                    .filter { it.value.active && !it.value.resumption && it.value.token != null }
                    .maxWithOrNull(
                        compareBy({ it.value.isPlaying == true }, { it.value.lastActive })
                    )
                    ?.let { Player(it.key, it.value) }
            }
            .distinctUntilChanged()
            .flatMapLatest { player ->
                if (player == null) {
                    flowOf(null)
                } else {
                    val controller = controllerFactory.create(player.data.token!!)
                    combine(playback(controller), look(player.data)) { playback, look ->
                        player.toCard(controller, playback, look)
                    }
                }
            }

    private fun playback(controller: MediaController): Flow<Playback> =
        callbackFlow {
                fun send() {
                    val metadata = controller.metadata
                    val duration = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
                    trySend(Playback(controller.playbackState, duration))
                }
                val callback =
                    object : MediaController.Callback() {
                        override fun onPlaybackStateChanged(state: PlaybackState?) = send()

                        override fun onMetadataChanged(metadata: MediaMetadata?) = send()
                    }
                controller.registerCallback(callback, context.mainThreadHandler)
                send()
                awaitClose { controller.unregisterCallback(callback) }
            }
            .conflate()

    private fun look(data: MediaData): Flow<Look> =
        flowOf(data).map { loadLook(it) }.flowOn(backgroundDispatcher)

    @Synchronized
    private fun loadLook(data: MediaData): Look {
        val cover = data.artwork
        val same =
            data.packageName == lastPackage &&
                (cover === lastCover || (cover != null && lastCover?.sameAs(cover) == true))
        if (!same) {
            val artwork = cover?.let { loadCover(it) }
            val icon = loadAppIcon(data)
            lastLook = Look(artwork?.asImageBitmap(), (artwork ?: icon)?.let { colorsOf(it) }, icon)
            lastCover = cover
            lastPackage = data.packageName
        }
        return lastLook
    }

    private fun loadCover(icon: Icon): Bitmap? {
        val drawable = icon.loadDrawable(context) ?: return null
        val width = drawable.intrinsicWidth
        val height = drawable.intrinsicHeight
        if (width <= 0 || height <= 0) return null
        val scale = (MAX_COVER_PX.toFloat() / max(width, height)).coerceAtMost(1f)
        val cover =
            drawable.toBitmap(
                (width * scale).roundToInt().coerceAtLeast(1),
                (height * scale).roundToInt().coerceAtLeast(1),
            )
        // The owner of the icon may recycle its bitmap, and hardware ones have no readable pixels.
        return cover.copy(Bitmap.Config.ARGB_8888, false)
    }

    private fun loadAppIcon(data: MediaData): Bitmap? =
        try {
            context.packageManager
                .getApplicationInfoAsUser(data.packageName, 0, data.userId)
                .loadIcon(context.packageManager)
                .toBitmap(APP_ICON_PX, APP_ICON_PX)
        } catch (e: Exception) {
            Log.w(TAG, "No icon for ${data.packageName}")
            null
        }

    /** What MediaControlPanel takes from a cover. */
    private fun colorsOf(bitmap: Bitmap): MediaColors {
        val scheme =
            ColorScheme(
                    WallpaperColors.fromBitmap(bitmap),
                    /* darkTheme = */ false,
                    ThemeStyle.CONTENT,
                )
                .materialScheme
        return MediaColors(
            background = Color(scheme.onSurface),
            primary = Color(scheme.primaryFixed),
            onPrimary = Color(scheme.onPrimaryFixed),
        )
    }

    private fun Player.toCard(
        controller: MediaController,
        playback: Playback,
        look: Look,
    ): MusicCard {
        val state = playback.state
        val playing = state?.isActive ?: (data.isPlaying == true)
        val moving = state?.state == PlaybackState.STATE_PLAYING
        val controls = controller.transportControls
        fun ifAllowed(action: Long, run: () -> Unit): (() -> Unit)? =
            if (state != null && state.actions and action != 0L) touches.guard(run) else null

        return MusicCard(
            key = key,
            appName = data.app,
            appIcon = look.icon?.let { BitmapDrawable(context.resources, it) },
            title = data.song?.toString().orEmpty(),
            artist = data.artist?.toString().orEmpty(),
            artwork = look.artwork,
            colors = look.colors,
            playing = playing,
            position =
                state?.let {
                    PlaybackPosition(
                        position = it.position.coerceAtLeast(0),
                        updatedAt = it.lastPositionUpdateTime,
                        speed = if (moving) it.playbackSpeed else 0f,
                        duration = playback.duration,
                    )
                },
            onPlayPause = touches.guard { if (playing) controls.pause() else controls.play() },
            onPrevious =
                ifAllowed(PlaybackState.ACTION_SKIP_TO_PREVIOUS) { controls.skipToPrevious() },
            onNext = ifAllowed(PlaybackState.ACTION_SKIP_TO_NEXT) { controls.skipToNext() },
            onSeek =
                if (state != null && state.actions and PlaybackState.ACTION_SEEK_TO != 0L) {
                    { controls.seekTo(it) }
                } else {
                    null
                },
            startAction = data.semanticActions?.custom0?.toExtraButton(),
            endAction = data.semanticActions?.custom1?.toExtraButton(),
            uid = data.appUid.takeIf { it > 0 },
            outputName = data.device?.name?.toString(),
            onOutput = touches.guard { showOutputs(data) },
            onOpen =
                data.clickIntent?.let { intent ->
                    touches.guard { activityStarter.get().postStartActivityDismissingKeyguard(intent) }
                },
        )
    }

    private fun SystemMediaAction.toExtraButton(): MediaAction? {
        val icon = icon ?: return null
        val action = action ?: return null
        return MediaAction(icon, contentDescription?.toString().orEmpty(), touches.guard { action.run() })
    }

    private fun showOutputs(data: MediaData) =
        outputDialogManager
            .get()
            .createAndShow(
                packageName = data.packageName,
                aboveStatusBar = true,
                view = null,
                userHandle = UserHandle.getUserHandleForUid(data.appUid),
                token = data.token,
            )

    private companion object {
        const val TAG = "EnhancedLiveBar"
        const val MAX_COVER_PX = 900
        const val APP_ICON_PX = 96
    }
}
