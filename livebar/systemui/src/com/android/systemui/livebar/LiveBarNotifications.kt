/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.livebar

import android.content.Context
import android.content.pm.ApplicationInfo
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.os.SystemClock
import android.os.UserHandle
import android.util.Log
import android.util.LruCache
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dagger.qualifiers.Background
import com.android.systemui.keyguard.domain.interactor.KeyguardInteractor
import com.android.systemui.plugins.ActivityStarter
import com.android.systemui.statusbar.notification.domain.interactor.ActiveNotificationsInteractor
import com.android.systemui.statusbar.notification.promoted.shared.model.PromotedNotificationContentModel
import com.android.systemui.statusbar.notification.promoted.shared.model.PromotedNotificationContentModel.When
import com.android.systemui.statusbar.notification.shared.ActiveNotificationModel
import com.android.systemui.statusbar.notification.shared.CallType
import com.android.systemui.statusbar.policy.domain.interactor.SensitiveNotificationProtectionInteractor
import dagger.Lazy
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import org.lineageos.enhanced.livebar.LiveCard
import org.lineageos.enhanced.livebar.LiveTimer
import org.lineageos.enhanced.livebar.NotificationsCard

/** The live notifications as a card each, and one card for all the others. */
@SysUISingleton
class LiveBarNotifications
@Inject
constructor(
    @Application private val context: Context,
    @Background private val backgroundDispatcher: CoroutineDispatcher,
    keyguardInteractor: KeyguardInteractor,
    protectionInteractor: SensitiveNotificationProtectionInteractor,
    notificationsInteractor: ActiveNotificationsInteractor,
    private val activityStarter: Lazy<ActivityStarter>,
    private val touches: LiveBarTouches,
) {
    /** One notification at one time. A new message in a chat counts as a new one. */
    data class Arrival(val key: String, val time: Long)

    data class Content(
        val live: List<LiveCard>,
        val others: NotificationsCard?,
        /** What may bring the card of the others to the front. */
        val arrivals: Set<Arrival>,
    )

    // Icons are loaded again only when a notification brings a new one.
    private val icons = LruCache<String, Pair<Icon, Drawable>>(MAX_ICONS)
    private val appIcons = LruCache<String, Drawable>(MAX_ICONS)
    private val launcherIcons = LruCache<String, Boolean>(MAX_ICONS)

    /** As on the always-on display: private details only while a trust agent keeps it unlocked. */
    private val showsPrivate: Flow<Boolean> =
        combine(keyguardInteractor.hasTrust, protectionInteractor.isSensitiveStateActive) {
                hasTrust,
                isSensitive ->
                hasTrust && !isSensitive
            }
            .distinctUntilChanged()

    /**
     * [withLive] is off while live notifications belong to the others. [withAppIcons] shows the
     * others with the icons of their apps.
     */
    fun content(withLive: Boolean, withAppIcons: Boolean): Flow<Content> =
        combine(
                notifications,
                clearable,
                showsPrivate,
            ) { all, clearable, showsPrivate ->
                val (live, others) = all.partition { withLive && it.isLive() }
                Content(
                    live = live.mapNotNull { it.toCard(showsPrivate) },
                    others = others.toCard(clearable, withAppIcons),
                    arrivals =
                        others
                            .filter { !it.isSilent && !it.isOngoingEvent && !it.isForegroundService }
                            .mapTo(mutableSetOf()) { Arrival(it.key, it.whenTime) },
                )
            }
            .flowOn(backgroundDispatcher)

    /**
     * The live ones on the unlocked phone, with all their details unless the screen is shared. Only
     * collect it while the phone is unlocked.
     */
    val unlockedLive: Flow<List<LiveCard>> =
        combine(
                notificationsInteractor.topLevelRepresentativeNotifications,
                protectionInteractor.isSensitiveStateActive,
            ) { all, isSensitive ->
                all.filter { it.isLive() }.mapNotNull { it.toCard(showsPrivate = !isSensitive) }
            }
            .distinctUntilChanged()
            .flowOn(backgroundDispatcher)

    private val notifications = notificationsInteractor.topLevelRepresentativeNotifications
    private val clearable = notificationsInteractor.hasClearableNotifications

    private fun ActiveNotificationModel.isLive() =
        promotedContent != null || callType == CallType.Ongoing

    private fun ActiveNotificationModel.toCard(showsPrivate: Boolean): LiveCard? {
        val content =
            promotedContent?.let { if (showsPrivate) it.privateVersion else it.publicVersion }
        val isCall = callType == CallType.Ongoing
        val title = content?.title?.toString().orEmpty()
        return LiveCard(
            key = key,
            appName = appName,
            appIcon = loadAppIcon(),
            icon = loadIcon(),
            title = title.ifEmpty { appName },
            text = content?.text?.toString().orEmpty(),
            timer = content?.timer() ?: if (isCall) callTimer() else null,
            progress = content?.progress(),
            isCall = isCall,
            shortText = content?.shortCriticalText,
            uid = uid,
            onOpen =
                contentIntent?.let { intent ->
                    touches.guard { activityStarter.get().postStartActivityDismissingKeyguard(intent) }
                },
        )
    }

    private fun PromotedNotificationContentModel.timer(): LiveTimer? =
        (time as? When.Chronometer)?.let { LiveTimer(it.elapsedRealtimeMillis, it.isCountDown) }

    private fun ActiveNotificationModel.callTimer(): LiveTimer? {
        val age = System.currentTimeMillis() - whenTime
        if (whenTime <= 0 || age < 0) return null
        return LiveTimer(SystemClock.elapsedRealtime() - age, countDown = false)
    }

    private fun PromotedNotificationContentModel.progress(): Float? {
        newProgress?.let {
            if (it.isIndeterminate) return UNKNOWN_PROGRESS
            val max = it.progressMax
            return if (max > 0) it.progress.toFloat() / max else null
        }
        oldProgress?.let {
            if (it.isIndeterminate) return UNKNOWN_PROGRESS
            return if (it.max > 0) it.progress.toFloat() / it.max else null
        }
        return null
    }

    private fun List<ActiveNotificationModel>.toCard(
        clearable: Boolean,
        withAppIcons: Boolean,
    ): NotificationsCard? {
        if (isEmpty()) return null
        val apps = sortedByDescending { it.whenTime }.distinctBy { it.packageName }
        val shown =
            apps.take(MAX_SHOWN_ICONS).mapNotNull { app -> app.loadIcon()?.let { app to it } }
        return NotificationsCard(
            count = size,
            icons = shown.map { (_, icon) -> icon },
            appNames = apps.map { it.appName },
            clearable = clearable,
            appIcons =
                if (withAppIcons) {
                    shown.map { (app, _) -> if (app.hasLauncherIcon()) app.loadAppIcon() else null }
                } else {
                    emptyList()
                },
        )
    }

    private fun ActiveNotificationModel.loadIcon(): Drawable? {
        val icon = statusBarIcon ?: shelfIcon ?: return null
        icons.get(key)?.let { (last, drawable) -> if (last.sameAs(icon)) return drawable }
        val drawable =
            try {
                icon.loadDrawableAsUser(context, UserHandle.getUserId(uid))
            } catch (e: RuntimeException) {
                Log.w(TAG, "No icon for $packageName")
                null
            } ?: return null
        icons.put(key, icon to drawable)
        return drawable
    }

    /** As in NotificationIconStyleProvider: parts of the system without an icon keep the symbol. */
    private fun ActiveNotificationModel.hasLauncherIcon(): Boolean {
        val id = "$uid:$packageName"
        launcherIcons.get(id)?.let { return it }
        return try {
            val packages =
                context.createContextAsUser(UserHandle.getUserHandleForUid(uid), 0).packageManager
            val isSystem =
                packages.getApplicationInfo(packageName, 0).flags and
                    ApplicationInfo.FLAG_SYSTEM != 0
            (!isSystem || packages.getLaunchIntentForPackage(packageName, true) != null).also {
                launcherIcons.put(id, it)
            }
        } catch (e: Exception) {
            false
        }
    }

    private fun ActiveNotificationModel.loadAppIcon(): Drawable? {
        val id = "$uid:$packageName"
        appIcons.get(id)?.let { return it }
        return try {
            context.packageManager
                .getApplicationInfoAsUser(packageName, 0, UserHandle.getUserId(uid))
                .loadIcon(context.packageManager)
                .also { appIcons.put(id, it) }
        } catch (e: Exception) {
            Log.w(TAG, "No app icon for $packageName")
            null
        }
    }

    private companion object {
        const val TAG = "EnhancedLiveBar"
        const val MAX_ICONS = 32
        const val MAX_SHOWN_ICONS = 3
        const val UNKNOWN_PROGRESS = -1f
    }
}
