/*
 * SPDX-FileCopyrightText: 2027 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

@file:OptIn(ExperimentalMaterial3Api::class)

package org.lineageos.enhanced.updater

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import org.lineageos.enhanced.artwork.OrbitView

private val PageMargin = 16.dp
private val Gap = 4.dp
private val TileShape = RoundedCornerShape(6.dp)
private val GroupShape = RoundedCornerShape(24.dp)

/** The page of the updater on phones. [build] is the installed build, for a report. */
@Composable
fun UpdatesScreen(
    page: UpdatesPage,
    build: String,
    onBack: () -> Unit,
    onPreferences: () -> Unit,
    onInstallFile: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    CompositionLocalProvider(LocalContentColor provides colors.onSurface) {
        Column(
            Modifier
                .fillMaxSize()
                .background(colors.surfaceContainer)
                .verticalScroll(rememberScrollState())
                .safeDrawingPadding()
                .padding(horizontal = PageMargin)
                .padding(top = 8.dp, bottom = 28.dp),
        ) {
            TitleBar(onBack, onPreferences)
            Planet(
                page.orbit,
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = 14.dp)
                    .widthIn(max = 386.dp)
                    .fillMaxWidth(),
            )
            Readout(page)
            Buttons(page)
            Details(page, build, onInstallFile)
        }
    }
}

@Composable
private fun TitleBar(onBack: () -> Unit, onPreferences: () -> Unit) {
    Row(
        Modifier.heightIn(min = 56.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundButton(PageIcons.Back, stringResource(R.string.updates_back),
            LocalContentColor.current, onBack)
        Label(stringResource(R.string.updates_title), 24.sp, 500,
            Modifier.weight(1f).semantics { heading() })
        RoundButton(PageIcons.Preferences, stringResource(R.string.updates_preferences),
            MaterialTheme.colorScheme.primary, onPreferences)
    }
}

@Composable
private fun RoundButton(
    icon: ImageVector, description: String, color: Color, onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceBright)
            .clickable(onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, Modifier.size(24.dp), color)
    }
}

@Composable
private fun Planet(percent: Float?, modifier: Modifier) {
    AndroidView(
        factory = { OrbitView(it) },
        // The text next to it says the same.
        modifier = modifier.clearAndSetSemantics {},
        update = { if (percent == null) it.setLooping() else it.setPercent(percent) },
    )
}

@Composable
private fun Readout(page: UpdatesPage) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 3.dp, top = 16.dp, end = 3.dp)
            .heightIn(min = 76.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                page.title,
                style = TextStyle(
                    fontSize = 27.sp, lineHeight = 31.sp, letterSpacing = (-.65).sp,
                    fontWeight = FontWeight(640), lineBreak = LineBreak.Heading,
                ).inTheme(),
            )
            Label(page.detail, 15.sp, 400, color = colors.onSurfaceVariant)
        }
        page.percent?.let { percent ->
            Text(
                buildAnnotatedString {
                    append(percent.toString())
                    withStyle(SpanStyle(fontSize = 26.sp, letterSpacing = 0.sp)) { append("%") }
                },
                Modifier.semantics {
                    progressBarRangeInfo = ProgressBarRangeInfo(percent / 100f, 0f..1f)
                },
                color = colors.primary,
                maxLines = 1,
                style = TextStyle(
                    fontSize = 46.sp, lineHeight = 46.sp, letterSpacing = (-1.4).sp,
                    fontWeight = FontWeight(680), fontFeatureSettings = "tnum",
                ).inTheme(),
            )
        }
    }
}

@Composable
private fun Buttons(page: UpdatesPage) {
    val colors = MaterialTheme.colorScheme
    val primary = page.primary
    // A light button in both themes would not stand out from a light page.
    val loud = if (isSystemInDarkTheme()) colors.primaryFixed to colors.onPrimaryFixed
        else colors.primary to colors.onPrimary
    val (container, content) =
        if (primary.quiet) colors.secondaryContainer to colors.onSecondaryContainer else loud
    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = primary.onClick,
            modifier = Modifier.weight(1f).heightIn(min = 56.dp),
            enabled = primary.enabled,
            shape = RoundedCornerShape(28.dp),
            colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = content),
        ) {
            Label(primary.label, 16.sp, 650, maxLines = 1)
        }
        page.secondary?.let { secondary ->
            OutlinedButton(
                onClick = secondary.onClick,
                modifier = Modifier.widthIn(min = 112.dp).heightIn(min = 56.dp),
                enabled = secondary.enabled,
                shape = RoundedCornerShape(28.dp),
                border = BorderStroke(1.5.dp, colors.secondaryContainer),
                contentPadding = PaddingValues(horizontal = 20.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onSurface),
            ) {
                Label(secondary.label, 16.sp, 600, maxLines = 1)
            }
        }
    }
}

@Composable
private fun Details(page: UpdatesPage, build: String, onInstallFile: () -> Unit) {
    val context = LocalContext.current
    var showOthers by remember { mutableStateOf(false) }
    Group(Modifier.padding(top = 22.dp)) {
        Row(
            Modifier.height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(Gap),
        ) {
            val date =
                if (page.isNewBuild) R.string.updates_new_build else R.string.updates_build_date
            Tile(stringResource(date), page.buildDate, Modifier.weight(1f))
            Tile(stringResource(R.string.updates_security_patch), page.securityPatch,
                Modifier.weight(1f))
        }
        if (page.others.isNotEmpty()) {
            LinkRow(
                PageIcons.Builds,
                stringResource(R.string.updates_others),
                pluralStringResource(
                    R.plurals.updates_others_summary, page.others.size, page.others.size),
            ) { showOthers = true }
        }
        page.extras.forEach { row ->
            LinkRow(row.icon, row.title, row.summary, enabled = row.enabled, onClick = row.onClick)
        }
        LinkRow(
            PageIcons.Changes, stringResource(R.string.updates_changes),
            stringResource(R.string.updates_changes_summary), PageIcons.Open,
        ) { context.openChanges() }
        LinkRow(
            PageIcons.Report, stringResource(R.string.updates_report),
            stringResource(R.string.updates_report_summary), PageIcons.Open,
        ) { context.openReport(build) }
        LinkRow(
            PageIcons.File, stringResource(R.string.updates_file),
            stringResource(R.string.updates_file_summary), onClick = onInstallFile,
        )
    }
    if (showOthers && page.others.isNotEmpty()) {
        PageSheet(stringResource(R.string.updates_others), onClose = { showOthers = false }) {
            Group {
                page.others.forEach { row ->
                    LinkRow(row.icon, row.title, row.summary,
                        container = MaterialTheme.colorScheme.surfaceContainerHighest) {
                        showOthers = false
                        row.onClick()
                    }
                }
            }
        }
    }
}

/** Says something in a sheet from the bottom, with one button to close it. */
@Composable
fun MessageSheet(title: String, text: String, onClose: () -> Unit) {
    PageSheet(title, onClose) {
        Label(text, 16.sp, 400, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun PageSheet(title: String, onClose: () -> Unit, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    ModalBottomSheet(
        onDismissRequest = onClose,
        containerColor = colors.surfaceBright,
        contentColor = colors.onSurface,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
    ) {
        Column(
            Modifier.padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Label(title, 24.sp, 600, Modifier.semantics { heading() })
            content()
            Button(
                onClick = onClose,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                shape = RoundedCornerShape(28.dp),
            ) {
                Label(stringResource(R.string.updates_done), 16.sp, 650)
            }
        }
    }
}

@Composable
private fun Group(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier.clip(GroupShape), verticalArrangement = Arrangement.spacedBy(Gap),
    ) { content() }
}

@Composable
private fun Tile(label: String, value: String, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier
            .fillMaxHeight()
            .background(colors.surfaceBright, TileShape)
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = 17.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Label(label, 13.sp, 500, color = colors.primary)
        Label(value, 17.sp, 600)
    }
}

private val PageRow.icon
    get() = when (kind) {
        PageRow.Kind.BUILD -> PageIcons.Builds
        PageRow.Kind.CHECK -> PageIcons.Check
        PageRow.Kind.EXPORT -> PageIcons.Export
        PageRow.Kind.DELETE -> PageIcons.Delete
    }

@Composable
private fun LinkRow(
    icon: ImageVector,
    title: String,
    summary: String,
    end: ImageVector = PageIcons.Chevron,
    enabled: Boolean = true,
    container: Color = MaterialTheme.colorScheme.surfaceBright,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clip(TileShape)
            .background(container)
            .clickable(enabled = enabled, onClick = onClick)
            .alpha(if (enabled) 1f else .5f)
            .heightIn(min = 62.dp)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(24.dp), colors.primary)
        Column(Modifier.weight(1f)) {
            Label(title, 16.sp, 500)
            if (summary.isNotEmpty()) {
                Label(summary, 14.sp, 400, color = colors.onSurfaceVariant)
            }
        }
        Icon(end, null, Modifier.size(22.dp), colors.onSurfaceVariant)
    }
}

@Composable
private fun Label(
    text: String,
    size: TextUnit,
    weight: Int,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
) = Text(
    text, modifier, color, maxLines = maxLines,
    style = TextStyle(
        fontSize = size, lineHeight = size * 1.4f, fontWeight = FontWeight(weight),
    ).inTheme(),
)

/** Keeps the font of the theme. */
@Composable
private fun TextStyle.inTheme() =
    copy(fontFamily = MaterialTheme.typography.bodyLarge.fontFamily)

/** Opens the release notes. */
fun Context.openChanges() = open(Uri.parse(getString(R.string.updates_changes_url)))

/** Opens a new issue that already names the build and the phone. */
private fun Context.openReport(build: String) = open(
    Uri.parse(getString(R.string.updates_report_url)).buildUpon()
        .appendQueryParameter("body", "Build: $build\nDevice: ${Build.MODEL}\n\n")
        .build())

private fun Context.open(address: Uri) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, address))
    } catch (_: ActivityNotFoundException) {
        // No browser
    }
}
