/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.livebar

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.Drawable
import android.provider.Telephony
import android.telecom.TelecomManager
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.findViewTreeLifecycleOwner
import com.android.compose.theme.LocalAndroidColorScheme
import com.android.compose.theme.PlatformTheme
import com.android.systemui.compose.ComposeInitializer
import com.android.systemui.res.R as SysUIR
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.lineageos.enhanced.livebar.ChargingCard
import org.lineageos.enhanced.livebar.ControlCard
import org.lineageos.enhanced.livebar.LiveBar
import org.lineageos.enhanced.livebar.LiveBarCard
import org.lineageos.enhanced.livebar.LiveBarGlass
import org.lineageos.enhanced.livebar.LiveBarOptions
import org.lineageos.enhanced.livebar.LiveBarState
import org.lineageos.enhanced.livebar.NotificationsCard

/**
 * The bar in the preview of the lock screen in Wallpaper & style. It shows examples, because
 * nothing private belongs there, and only those that are turned on. It can not be touched.
 *
 * Give it the full size of the lock screen. [barBottom] is the lower edge of the bar.
 */
@SuppressLint("ViewConstructor")
class LiveBarPreview(
    context: Context,
    private val barBottom: Int,
    private val options: StateFlow<LiveBarOptions?>,
    private val blurs: Flow<Boolean>,
    private val backgroundDispatcher: CoroutineDispatcher,
) : FrameLayout(context) {

    /** The root of the window, if the bar is the first there to use Compose. */
    private var ownedRoot: View? = null

    private class App(val name: String, val symbol: Drawable?, val icon: Drawable?)

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }

    // The preview is measured before it has a window, which Compose can not do.
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        val root = rootView
        if (root.findViewTreeLifecycleOwner() == null) {
            ComposeInitializer.onAttachedToWindow(root)
            ownedRoot = root
        }
        post {
            if (isAttachedToWindow && childCount == 0) {
                addView(ComposeView(context).apply { setContent { PlatformTheme { Bar() } } })
            }
        }
    }

    override fun onDetachedFromWindow() {
        removeAllViews()
        ownedRoot?.let { ComposeInitializer.onDetachedFromWindow(it) }
        ownedRoot = null
        super.onDetachedFromWindow()
    }

    override fun dispatchTouchEvent(event: MotionEvent) = false

    @Composable
    private fun Bar() {
        val options by options.collectAsStateWithLifecycle()
        val blurs by blurs.collectAsStateWithLifecycle(false)
        val apps by
            produceState<List<App>?>(null) {
                value = withContext(backgroundDispatcher) { loadApps() }
            }
        val cards = remember(options, apps) { examples(options ?: return@remember emptyList(), apps) }
        val state = remember { LiveBarState() }
        val colors = LocalAndroidColorScheme.current
        // The outer one always gets the full height.
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier.fillMaxWidth().height(with(LocalDensity.current) { barBottom.toDp() }),
                contentAlignment = Alignment.BottomCenter,
            ) {
                LiveBar(
                    cards = cards,
                    state = state,
                    glass =
                        if (blurs) LiveBarGlass(colors.surfaceEffect1, colors.surfaceEffect3)
                        else null,
                    onRemove = {},
                    onSettings = {},
                )
            }
        }
    }

    private fun examples(options: LiveBarOptions, apps: List<App>?): List<LiveBarCard> = buildList {
        // Not another card for a moment, until the apps are loaded.
        if (apps == null) return@buildList
        if (options.notifications && apps.isNotEmpty()) {
            add(
                NotificationsCard(
                    count = apps.size,
                    icons = apps.mapNotNull { it.symbol },
                    appNames = apps.map { it.name },
                    clearable = true,
                    appIcons = if (options.appIcons) apps.map { it.icon } else emptyList(),
                )
            )
        }
        if (options.charging) add(ChargingCard(EXAMPLE_LEVEL, timeLeft = null))
        if (options.torch) {
            add(
                ControlCard(
                    ControlCard.Kind.Torch,
                    icon = context.getDrawable(SysUIR.drawable.vd_flashlight_on),
                    title = context.getString(SysUIR.string.quick_settings_flashlight_label),
                    text = context.getString(SysUIR.string.switch_bar_on),
                )
            )
        }
    }

    /** The apps for messages and calls. */
    private fun loadApps(): List<App> {
        val messages = Telephony.Sms.getDefaultSmsPackage(context)
        val phone = context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage
        return listOf(messages to SysUIR.drawable.ic_message, phone to SysUIR.drawable.ic_call)
            .mapNotNull { (name, symbol) ->
                try {
                    val packages = context.packageManager
                    val app = packages.getApplicationInfo(name ?: return@mapNotNull null, 0)
                    App(
                        app.loadLabel(packages).toString(),
                        context.getDrawable(symbol),
                        app.loadIcon(packages),
                    )
                } catch (e: Exception) {
                    // Without this app.
                    null
                }
            }
    }

    private companion object {
        const val EXAMPLE_LEVEL = 80
    }
}
