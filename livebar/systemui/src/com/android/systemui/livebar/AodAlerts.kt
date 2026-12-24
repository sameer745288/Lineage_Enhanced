/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.livebar

import android.app.Notification
import android.content.Context
import android.graphics.drawable.Drawable
import android.util.Log
import android.view.accessibility.AccessibilityManager
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dagger.qualifiers.Background
import com.android.systemui.statusbar.notification.collection.NotificationEntry
import com.android.systemui.statusbar.notification.collection.notifcollection.CommonNotifCollection
import com.android.systemui.statusbar.notification.collection.notifcollection.NotifCollectionListener
import com.android.systemui.statusbar.notification.headsup.AvalancheController
import com.android.systemui.statusbar.notification.headsup.HeadsUpManager
import com.android.systemui.statusbar.notification.headsup.OnHeadsUpChangedListener
import dagger.Lazy
import javax.inject.Inject
import kotlin.streams.toList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.lineageos.enhanced.livebar.AodAlert

/**
 * The notifications that light up the always-on display, one after the other. A new one waits
 * behind the one in front and then has its full time too.
 *
 * Android would cut the first one short and forget all but one of the others. So its alerts only
 * keep the display on here, and end when all have been shown. Everything runs on the main thread.
 */
@SysUISingleton
class AodAlerts
@Inject
constructor(
    @Application private val context: Context,
    @Application private val scope: CoroutineScope,
    @Background private val backgroundDispatcher: CoroutineDispatcher,
    private val headsUpManager: HeadsUpManager,
    private val avalancheController: AvalancheController,
    private val notifCollection: Lazy<CommonNotifCollection>,
    private val touches: LiveBarTouches,
) {
    /** The time tells a new message in a chat from the one before. */
    private data class Shown(val key: String, val alertedAt: Long)

    /** [revision] changes with the content of any of them. */
    private data class Queue(val entries: List<NotificationEntry>, val revision: Int = 0)

    /** The first one is in front. */
    private val queue = MutableStateFlow(Queue(emptyList()))

    /** Were in front already, but Android still knows them as alerts. */
    private val finished = mutableSetOf<Shown>()

    /** Were in front and are still in line, because a finger went on to another one. */
    private val seen = mutableSetOf<Shown>()

    /** Alerts of Android that do not end by themselves meanwhile. */
    private val paused = mutableSetOf<String>()

    private val heldByFinger = MutableStateFlow(false)

    private val _needsStock = MutableStateFlow(false)

    /** Whether one of them needs its buttons, like a call. Android shows all of them then. */
    val needsStock = _needsStock.asStateFlow()

    val cards: StateFlow<List<AodAlert>> =
        queue
            .flatMapLatest { (entries, _) ->
                if (entries.isEmpty()) flowOf(emptyList())
                else combine(entries.map { entry -> entry.card() }) { it.toList() }
            }
            .flowOn(backgroundDispatcher)
            .stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** Takes over the alerts of Android until it is cancelled. */
    suspend fun run(isPulsing: Flow<Boolean>) {
        val alerts =
            object : OnHeadsUpChangedListener {
                override fun onHeadsUpStateChanged(entry: NotificationEntry, isHeadsUp: Boolean) {
                    // Android is not done with this change yet.
                    scope.launch { update() }
                }
            }
        val updates =
            object : NotifCollectionListener {
                override fun onEntryUpdated(entry: NotificationEntry) {
                    if (entry in queue.value.entries) {
                        queue.value = queue.value.let { it.copy(revision = it.revision + 1) }
                    }
                }
            }
        isRunning = true
        headsUpManager.addListener(alerts)
        notifCollection.get().addCollectionListener(updates)
        try {
            coroutineScope {
                update()
                launch { lookForWaitingOnes() }
                launch { followTime(isPulsing) }
                awaitCancellation()
            }
        } finally {
            isRunning = false
            headsUpManager.removeListener(alerts)
            notifCollection.get().removeCollectionListener(updates)
            letGo()
            _needsStock.value = false
        }
    }

    private var isRunning = false

    /** Android tells nobody about an alert that waits, so this looks while one is shown. */
    private suspend fun lookForWaitingOnes() {
        queue
            .map { it.entries.isNotEmpty() }
            .distinctUntilChanged()
            .collectLatest { isShowing ->
                while (isShowing) {
                    delay(LOOK_MS)
                    update()
                }
            }
    }

    private suspend fun followTime(isPulsing: Flow<Boolean>) {
        val accessibility = context.getSystemService(AccessibilityManager::class.java)!!
        combine(
                queue.map { it.entries.firstOrNull()?.shown() },
                isPulsing,
                heldByFinger,
            ) { front, isLit, isHeld ->
                // Counts anew when the display lights up.
                front?.takeIf { !isHeld } to isLit
            }
            .distinctUntilChanged()
            .collectLatest { (front, _) ->
                if (front == null) return@collectLatest
                delay(
                    accessibility
                        .getRecommendedTimeoutMillis(
                            SHOW_MS,
                            AccessibilityManager.FLAG_CONTENT_TEXT or
                                AccessibilityManager.FLAG_CONTENT_CONTROLS,
                        )
                        .toLong()
                )
                putBack(front.key)
            }
    }

    private fun update() {
        if (!isRunning) return
        val showing = headsUpManager.allEntries.toList()
        val waiting = avalancheController.getWaitingEntryList().mapNotNull { it.mEntry }
        val alerting = showing + waiting

        _needsStock.value = alerting.any { it.needsButtons() }
        if (_needsStock.value || showing.isEmpty()) {
            letGo()
            return
        }

        finished.retainAll(alerting.mapTo(mutableSetOf()) { it.shown() })
        val before = queue.value.entries
        val entries = before.filterTo(mutableListOf()) { it.exists() }
        for (entry in alerting.sortedBy { it.sbn.postTime }) {
            if (entry in entries || entry.shown() in finished) continue
            // The pill counts the others.
            if (entries.size < MAX_CARDS) entries += entry else finished += entry.shown()
        }
        if (entries.isEmpty()) {
            endAlerts()
            return
        }
        for (entry in showing) {
            if (paused.add(entry.key)) headsUpManager.setHeadsUpDismissTimerPaused(entry.key, true)
        }
        if (entries != before) queue.value = queue.value.copy(entries = entries)
    }

    /** Leaves the alerts to Android again. */
    private fun letGo() {
        queue.value = Queue(emptyList())
        finished.clear()
        seen.clear()
        heldByFinger.value = false
        paused.forEach { headsUpManager.setHeadsUpDismissTimerPaused(it, false) }
        paused.clear()
    }

    /** All were shown. The display goes back to sleep. */
    private fun endAlerts() {
        queue.value = Queue(emptyList())
        heldByFinger.value = false
        // The waiting ones first, or the end of the other would show them.
        val waiting = avalancheController.getWaitingKeys()
        val showing = headsUpManager.allEntries.toList().map { it.key }
        for (key in waiting + showing) headsUpManager.removeNotification(key, true, REASON)
        paused.clear()
    }

    private fun take(key: String): NotificationEntry? {
        val entry = queue.value.entries.firstOrNull { it.key == key } ?: return null
        finished += entry.shown()
        seen -= entry.shown()
        heldByFinger.value = false
        queue.value = queue.value.let { it.copy(entries = it.entries - entry) }
        return entry
    }

    /** Ends the turn of this one and of those that were seen. The notifications stay. */
    fun putBack(key: String) {
        if (take(key) == null) return
        queue.value.entries.filter { it.shown() in seen }.forEach { take(it.key) }
        if (queue.value.entries.isEmpty()) endAlerts()
    }

    /** Goes on to the next one, or back to the one before. */
    fun turn(steps: Int) {
        val entries = queue.value.entries
        if (entries.size < 2) return
        seen += entries.first().shown()
        val turned =
            if (steps > 0) entries.drop(1) + entries.first()
            else listOf(entries.last()) + entries.dropLast(1)
        queue.value = queue.value.copy(entries = turned)
    }

    /** Returns whether it was cleared, and not only brushed in a pocket. */
    fun clear(key: String): Boolean {
        if (touches.isFalseSwipe()) return false
        val row = queue.value.entries.firstOrNull { it.key == key }?.row ?: return false
        take(key)
        val next = queue.value.entries.firstOrNull()
        if (next != null && headsUpManager.allEntries.allMatch { it.key == key }) {
            // Something has to keep the display on when the alert of this one ends.
            if (!avalancheController.isWaiting(next.key)) headsUpManager.showNotification(next)
        }
        // The same as a swipe on the notification itself.
        if (headsUpManager.isHeadsUpEntry(key)) headsUpManager.addSwipedOutNotification(key)
        paused -= key
        row.performDismiss(false)
        return true
    }

    /** The time stops while a finger holds the card. */
    fun hold(isHeld: Boolean) {
        heldByFinger.value = isHeld
    }

    private fun NotificationEntry.shown() = Shown(key, lastAudiblyAlertedMs)

    private fun NotificationEntry.exists() = notifCollection.get().getEntry(key) === this

    private fun NotificationEntry.needsButtons() =
        sbn.notification.fullScreenIntent != null ||
            sbn.notification.isStyle(Notification.CallStyle::class.java)

    /** Android decides whether the lock screen has to hide the content. */
    private fun NotificationEntry.card(): Flow<AodAlert> = isSensitive.map { toCard(it) }

    private fun NotificationEntry.toCard(isSensitive: Boolean): AodAlert {
        val notification = sbn.notification
        val extras = (if (isSensitive) notification.publicVersion else notification)?.extras
        fun text(vararg keys: String) =
            keys.firstNotNullOfOrNull { key ->
                extras?.getCharSequence(key)?.toString()?.trim()?.ifEmpty { null }
            }
        val appName = loadAppName()
        val title = text(Notification.EXTRA_TITLE, Notification.EXTRA_TITLE_BIG)
        val text = text(Notification.EXTRA_TEXT, Notification.EXTRA_BIG_TEXT)
        val hidden = context.getString(com.android.internal.R.string.notification_hidden_text)
        return AodAlert(
            key = key,
            icon = loadSmallIcon(),
            appName = appName,
            title = title ?: appName,
            text = text ?: if (title == null) hidden else "",
            clearable = row?.canViewBeDismissed() == true,
        )
    }

    private fun NotificationEntry.loadAppName(): String =
        try {
            context.packageManager
                .getApplicationInfoAsUser(sbn.packageName, 0, sbn.user)
                .loadLabel(context.packageManager)
                .toString()
        } catch (e: Exception) {
            Log.w(TAG, "No app name for ${sbn.packageName}")
            sbn.packageName
        }

    private fun NotificationEntry.loadSmallIcon(): Drawable? =
        try {
            sbn.notification.smallIcon?.loadDrawableAsUser(context, sbn.user.identifier)
        } catch (e: RuntimeException) {
            Log.w(TAG, "No icon for ${sbn.packageName}")
            null
        }

    private companion object {
        const val TAG = "EnhancedLiveBar"
        const val REASON = "EnhancedLiveBar"
        /** As long as Android shows an alert. */
        const val SHOW_MS = 5000
        const val LOOK_MS = 200L
        /** The one in front and the two edges below it. */
        const val MAX_CARDS = 3
    }
}
