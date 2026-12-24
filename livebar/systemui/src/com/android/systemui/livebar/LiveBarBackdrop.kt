/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.livebar

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import com.android.internal.graphics.ColorUtils
import com.android.internal.graphics.drawable.BackgroundBlurDrawable
import com.android.settingslib.Utils
import com.android.systemui.res.R
import com.android.systemui.shade.ui.ShadeColors
import kotlin.math.roundToInt

/**
 * Blurs and tints the wallpaper while a card is open, like the shade does while it is pulled down.
 * It is behind everything else on the lock screen, so the clock and the lock icon stay clear.
 */
@SuppressLint("ViewConstructor")
class LiveBarBackdrop(context: Context, private val viewModel: LiveBarViewModel) : View(context) {

    private var blur: BackgroundBlurDrawable? = null
    private var progress = 0f
    private var blurs = false
    private var tint = Color.TRANSPARENT

    init {
        visibility = INVISIBLE
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        blur = viewRootImpl?.createBackgroundBlurDrawable()?.apply { setXfermode(null) }
        background = blur
    }

    override fun onDetachedFromWindow() {
        background = null
        blur = null
        super.onDetachedFromWindow()
    }

    /** From 0 (not there) to 1. */
    fun show(progress: Float, blurs: Boolean) {
        val shown = progress.coerceIn(0f, 1f)
        if (shown == this.progress && blurs == this.blurs) return
        // The wallpaper and the theme can only have changed while it was closed.
        if (this.progress == 0f || blurs != this.blurs) tint = findTint(blurs)
        this.progress = shown
        this.blurs = blurs
        blur?.setBlurRadius(if (blurs) viewModel.shadeBlurRadius(shown) else 0)
        visibility = if (shown > 0f) VISIBLE else INVISIBLE
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val alpha = (Color.alpha(tint) * progress).roundToInt()
        canvas.drawColor(ColorUtils.setAlphaComponent(tint, alpha))
    }

    /** The color of the shade that suits the text on this wallpaper, whatever the theme is. */
    private fun findTint(blurs: Boolean): Int {
        val isTextDark = ColorUtils.calculateLuminance(textColor(context)) < 0.5
        if (!blurs) {
            return ColorUtils.setAlphaComponent(if (isTextDark) Color.WHITE else Color.BLACK, DIM)
        }
        val night =
            if (isTextDark) Configuration.UI_MODE_NIGHT_NO else Configuration.UI_MODE_NIGHT_YES
        val config = Configuration(resources.configuration)
        config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or night
        return ShadeColors.shadePanel(
            context.createConfigurationContext(config),
            blurSupported = true,
            withScrim = true,
        )
    }

    companion object {
        /** Without a blur, out of 255. */
        private const val DIM = 56

        /** Of the clock and everything else that is directly on the wallpaper. */
        fun textColor(context: Context) =
            Utils.getColorAttrDefaultColor(context, R.attr.wallpaperTextColor)
    }
}
