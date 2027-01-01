/*
 * SPDX-FileCopyrightText: 2027 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.updater.enhanced

import android.content.Context
import android.os.Build
import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.android.settingslib.spa.framework.compose.LocalNavController
import org.lineageos.enhanced.updater.MessageSheet
import org.lineageos.enhanced.updater.PageButton
import org.lineageos.enhanced.updater.PageRow
import org.lineageos.enhanced.updater.R
import org.lineageos.enhanced.updater.UpdatesPage
import org.lineageos.enhanced.updater.UpdatesScreen
import org.lineageos.enhanced.updater.openChanges
import org.lineageos.updater.R as UpdaterR
import org.lineageos.updater.data.Update
import org.lineageos.updater.deviceinfo.DeviceInfoUtils
import org.lineageos.updater.updates.action.UpdateAction
import org.lineageos.updater.updates.action.UpdateActionType
import org.lineageos.updater.updates.state.ProgressState
import org.lineageos.updater.updates.state.UpdateItemState
import org.lineageos.updater.updatescheck.UpdatesCheckState
import org.lineageos.updater.util.StringUtil

/** The updater's own state on the page of Lineage_Enhanced. Everything it does stays the same. */
@Composable
fun EnhancedUpdates(
    check: UpdatesCheckState,
    lastChecked: Long,
    items: List<UpdateItemState>,
    onAction: (UpdateAction, String) -> Unit,
    onCheck: () -> Unit,
    onInstallFile: () -> Unit,
    onPreferences: () -> Unit,
) {
    val context = LocalContext.current
    val navController = LocalNavController.current
    var chosenId by rememberSaveable { mutableStateOf<String?>(null) }
    var showLater by rememberSaveable { mutableStateOf(false) }
    // Nothing stops a check that runs. Cancel only stops waiting for it.
    var ignoreCheck by remember { mutableStateOf(false) }
    if (check != UpdatesCheckState.Checking) ignoreCheck = false

    // What is going on comes first, then what the user picked or imported, then the newest build.
    val item = items.firstOrNull { it.isActive }
        ?: items.firstOrNull { it.downloadId == chosenId }
        ?: items.firstOrNull { it.downloadId == Update.LOCAL_ID }
        ?: items.firstOrNull()
    val mapper = PageMapper(
        context, onAction, onCheck, onCancelCheck = { ignoreCheck = true },
        onLater = { showLater = true },
    )
    val page = when {
        item?.isActive == true -> mapper.update(item)
        check == UpdatesCheckState.Checking && !ignoreCheck -> mapper.checking()
        item?.isLocal == true -> mapper.update(item)
        check == UpdatesCheckState.NoInternet -> mapper.offline()
        item != null -> mapper.update(item)
        check == UpdatesCheckState.Error -> mapper.checkFailed()
        else -> mapper.current(lastChecked)
    }
    UpdatesScreen(
        // While something is going on, there is nothing else to choose.
        page = if (!page.isNewBuild || item?.isActive == true) page else page.copy(
            others = (items - item!!).map {
                PageRow(it.buildDate, it.buildVersion) { chosenId = it.downloadId }
            },
            extras = listOf(mapper.checkAgain(lastChecked, check)) + page.extras,
        ),
        build = DeviceInfoUtils.buildVersionIncremental,
        onBack = { navController.navigateBack() },
        onPreferences = onPreferences,
        onInstallFile = onInstallFile,
    )
    if (showLater) {
        MessageSheet(
            stringResource(R.string.updates_later_title),
            stringResource(R.string.updates_later_detail),
            onClose = { showLater = false },
        )
    }
}

/** True while an update downloads, installs or waits for the restart. */
private val UpdateItemState.isActive
    get() = progress != null || actions.primary.type == UpdateActionType.REBOOT

private class PageMapper(
    private val context: Context,
    private val onAction: (UpdateAction, String) -> Unit,
    private val onCheck: () -> Unit,
    private val onCancelCheck: () -> Unit,
    private val onLater: () -> Unit,
) {
    private val brand = context.getString(
        UpdaterR.string.header_build_version, DeviceInfoUtils.buildVersion)

    fun current(lastChecked: Long): UpdatesPage {
        val installed = text(
            R.string.updates_current_detail, brand, Build.VERSION.RELEASE_OR_PREVIEW_DISPLAY)
        return installed(
            R.string.updates_current,
            if (lastChecked <= 0) installed
            else installed + " " + text(R.string.updates_checked, time(lastChecked)),
            PageButton(text(R.string.updates_check), onClick = onCheck),
        )
    }

    fun checking() = installed(
        R.string.updates_checking, text(R.string.updates_checking_detail),
        PageButton(text(android.R.string.cancel), quiet = true, onClick = onCancelCheck),
    )

    fun offline() = installed(
        R.string.updates_offline, text(R.string.updates_offline_detail),
        PageButton(text(R.string.updates_try_again), onClick = onCheck),
    )

    fun checkFailed() = installed(
        R.string.updates_check_failed, text(R.string.updates_check_failed_detail),
        PageButton(text(R.string.updates_try_again), onClick = onCheck),
    )

    /** The large button is for the new build, so a check is a row below it. */
    fun checkAgain(lastChecked: Long, check: UpdatesCheckState) = PageRow(
        text(R.string.updates_check),
        when {
            check == UpdatesCheckState.Checking -> text(R.string.updates_checking_detail)
            check == UpdatesCheckState.NoInternet -> text(R.string.updates_offline)
            check == UpdatesCheckState.Error -> text(R.string.updates_check_failed)
            lastChecked > 0 -> text(R.string.updates_checked, time(lastChecked)).trimEnd('.')
            else -> ""
        },
        PageRow.Kind.CHECK,
        enabled = check == UpdatesCheckState.Idle || check == UpdatesCheckState.Error,
        onClick = onCheck,
    )

    private fun installed(title: Int, detail: String, primary: PageButton) = UpdatesPage(
        title = text(title),
        detail = detail,
        primary = primary,
        buildDate = StringUtil.formatBuildDate(context, DeviceInfoUtils.buildDateTimestamp),
        securityPatch = StringUtil.formatSecurityPatch(
            context, DeviceInfoUtils.buildSecurityPatch),
    )

    fun update(item: UpdateItemState): UpdatesPage {
        val progress = item.progress
        val percent = (progress as? ProgressState.Determinate)?.percent
        val name = listOf(item.buildVersion, item.buildDate).joinToString(" · ")
        val note = text(item.installNote, text(UpdaterR.string.brand_name))
        // The title, then the line below it
        val (title, detail) = when (item.actions.primary.type) {
            UpdateActionType.PAUSE_DOWNLOAD -> R.string.updates_downloading to
                (size(progress) ?: text(R.string.updates_downloading_detail))
            UpdateActionType.RESUME_DOWNLOAD ->
                if (item.says(UpdaterR.string.download_paused_error_notification)) {
                    R.string.updates_download_failed to
                        text(R.string.updates_download_failed_detail)
                } else {
                    R.string.updates_paused to text(R.string.updates_paused_detail)
                }
            UpdateActionType.PAUSE_INSTALL, UpdateActionType.CANCEL_INSTALL ->
                (if (progress is ProgressState.Indeterminate) R.string.updates_finishing
                    else R.string.updates_installing) to text(R.string.updates_installing_detail)
            UpdateActionType.RESUME_INSTALL ->
                R.string.updates_paused to text(R.string.updates_paused_detail)
            UpdateActionType.REBOOT ->
                R.string.updates_restart to text(R.string.updates_restart_detail)
            else -> when {
                progress is ProgressState.Indeterminate ->
                    R.string.updates_verifying to text(R.string.updates_verifying_detail)
                item.says(UpdaterR.string.verification_failed_notification) ->
                    R.string.updates_verify_failed to text(R.string.updates_verify_failed_detail)
                item.says(UpdaterR.string.update_failed_notification) ->
                    R.string.updates_install_failed to text(R.string.updates_install_failed_detail)
                item.actions.primary.type in BLOCKED -> R.string.updates_blocked to note
                item.isLocal -> R.string.updates_ready to name
                else -> R.string.updates_available to name
            }
        }
        val waitsForRestart = item.actions.primary.type == UpdateActionType.REBOOT
        return UpdatesPage(
            title = text(title),
            detail = detail,
            orbit = if (waitsForRestart) 100f else percent,
            percent = percent?.toInt(),
            primary = button(item, item.actions.primary),
            secondary = when {
                item.actions.secondary != null -> button(item, item.actions.secondary!!)
                waitsForRestart -> PageButton(text(R.string.updates_later), onClick = onLater)
                progress != null -> null
                else -> PageButton(text(R.string.updates_whats_new)) { context.openChanges() }
            },
            isNewBuild = true,
            buildDate = item.buildDate,
            securityPatch = item.securityUpdate.ifEmpty { "–" },
            extras = item.actions.overflow.mapNotNull { fileAction(item, it) },
        )
    }

    private fun button(item: UpdateItemState, action: UpdateAction) = PageButton(
        label = if (action.type == UpdateActionType.REBOOT) text(R.string.updates_restart_now)
            else action.type.title(context),
        enabled = action.enabled,
        quiet = action.type in STOPPING,
        onClick = { onAction(action, item.downloadId) },
    )

    private fun fileAction(item: UpdateItemState, action: UpdateAction): PageRow? {
        val (kind, title) = when (action.type) {
            UpdateActionType.EXPORT -> PageRow.Kind.EXPORT to R.string.updates_export
            UpdateActionType.DELETE -> PageRow.Kind.DELETE to R.string.updates_delete
            else -> return null
        }
        return PageRow(text(title), item.fileSize, kind, action.enabled) {
            onAction(action, item.downloadId)
        }
    }

    /** Such as "310 MB of 1.2 GB · 4 minutes left" */
    private fun size(progress: ProgressState?) = (progress as? ProgressState.Determinate)?.let {
        listOf(it.downloadedSize, it.eta).filter(String::isNotEmpty).joinToString(" · ")
    }?.ifEmpty { null }

    private fun UpdateItemState.says(status: Int) = this.status == text(status)

    private fun time(millis: Long): String =
        if (DateUtils.isToday(millis)) DateFormat.getTimeFormat(context).format(millis)
        else DateUtils.formatDateTime(context, millis, DateUtils.FORMAT_ABBREV_ALL or
            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME)

    private fun text(id: Int, vararg values: Any): String = context.getString(id, *values)

    private companion object {
        val STOPPING = setOf(
            UpdateActionType.PAUSE_DOWNLOAD, UpdateActionType.PAUSE_INSTALL,
            UpdateActionType.CANCEL_INSTALL)
        val BLOCKED = setOf(
            UpdateActionType.SHOW_INFO, UpdateActionType.OPEN_GUIDE, UpdateActionType.DELETE)
    }
}
