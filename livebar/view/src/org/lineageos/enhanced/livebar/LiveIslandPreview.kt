/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.livebar

import android.annotation.SuppressLint
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/**
 * The island in the preview of the home screen in Wallpaper & style. It shows examples, only those
 * that are turned on, and nothing while the island is off. It can not be touched.
 */
@SuppressLint("ViewConstructor")
class LiveIslandPreview private constructor(context: Context, private val camera: CameraPixels) :
    FrameLayout(context) {

    private class CameraPixels(val center: Float, val size: Float)

    private var options by mutableStateOf(LiveIslandOptions.read(context.contentResolver))
    private val observer =
        object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                options = LiveIslandOptions.read(context.contentResolver)
            }
        }
    /** Null if the window already had one. */
    private var owner: PreviewOwner? = null

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }

    // The preview is measured before it has a window, which Compose can not do.
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        for (key in LiveIslandOptions.KEYS) {
            context.contentResolver.registerContentObserver(
                Settings.Secure.getUriFor(key),
                false,
                observer,
            )
        }
        observer.onChange(false)
        val root = rootView
        if (root.findViewTreeLifecycleOwner() == null) owner = PreviewOwner(root)
        post {
            if (isAttachedToWindow && childCount == 0) {
                addView(ComposeView(context).apply { setContent { PreviewTheme { Island() } } })
            }
        }
    }

    // Compose has already left with the window. Removing its view here would detach it twice.
    override fun onDetachedFromWindow() {
        context.contentResolver.unregisterContentObserver(observer)
        owner?.leave()
        owner = null
        super.onDetachedFromWindow()
    }

    override fun dispatchTouchEvent(event: MotionEvent) = false

    @Composable
    private fun Island() {
        val examples = remember { LiveIslandExamples(context) }
        val hole =
            with(LocalDensity.current) { CameraHole(camera.center.toDp(), camera.size.toDp()) }
        LiveIsland(examples.all(options), remember { LiveIslandState() }, hole, onHide = {})
    }

    /** What Compose needs from a window without an activity. */
    private class PreviewOwner(private val root: View) : SavedStateRegistryOwner {
        private val registry = LifecycleRegistry(this)
        private val savedState =
            SavedStateRegistryController.create(this).apply { performRestore(null) }

        override val lifecycle: Lifecycle
            get() = registry

        override val savedStateRegistry
            get() = savedState.savedStateRegistry

        init {
            root.setViewTreeLifecycleOwner(this)
            root.setViewTreeSavedStateRegistryOwner(this)
            registry.currentState = Lifecycle.State.RESUMED
        }

        fun leave() {
            registry.currentState = Lifecycle.State.DESTROYED
            root.setViewTreeLifecycleOwner(null)
            root.setViewTreeSavedStateRegistryOwner(null)
        }
    }

    companion object {
        /**
         * Puts the island over [screen], which is already in [root] with the size and the scale of
         * the preview. A phone without a camera hole in the middle has no island.
         */
        @JvmStatic
        fun addTo(root: ViewGroup, screen: View) {
            val context = screen.context
            val hole =
                context.display?.findCameraHole(context.resources.displayMetrics.density) ?: return
            val preview =
                LiveIslandPreview(context, CameraPixels(hole.centerY(), hole.width())).apply {
                    scaleX = screen.scaleX
                    scaleY = screen.scaleY
                }
            root.addView(preview, LayoutParams(screen.layoutParams as LayoutParams))
        }
    }
}
