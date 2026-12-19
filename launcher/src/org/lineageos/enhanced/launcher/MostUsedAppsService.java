/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.launcher;

import android.app.prediction.AppPredictionContext;
import android.app.prediction.AppPredictionSessionId;
import android.app.prediction.AppTarget;
import android.app.prediction.AppTargetEvent;
import android.app.prediction.AppTargetId;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.os.CancellationSignal;
import android.os.Process;
import android.os.UserHandle;
import android.service.appprediction.AppPredictionService;
import android.util.ArrayMap;
import android.util.Log;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Fills the suggestion row of the app drawer with the apps opened most in the last two weeks.
 * Usage data stays on the device: Android already collects it, and this service stores nothing.
 *
 * Other users of the service, such as the share sheet, get empty answers. They then use their own
 * sorting, as on a device without a suggestion service.
 */
public class MostUsedAppsService extends AppPredictionService {

    private static final String TAG = "MostUsedAppsService";
    /** The surface of the Launcher3 app drawer row. */
    private static final String SURFACE_APP_DRAWER = "home";
    private static final Duration PERIOD = Duration.ofDays(14);

    private final ExecutorService mExecutor = Executors.newSingleThreadExecutor();
    /** App drawer sessions, with the number of apps each one shows. */
    private final Map<AppPredictionSessionId, Integer> mDrawerSessions = new ArrayMap<>();

    @Override
    public void onCreatePredictionSession(
            AppPredictionContext context, AppPredictionSessionId sessionId) {
        if (SURFACE_APP_DRAWER.equals(context.getUiSurface())) {
            mDrawerSessions.put(sessionId, context.getPredictedTargetCount());
        }
    }

    @Override
    public void onDestroyPredictionSession(AppPredictionSessionId sessionId) {
        mDrawerSessions.remove(sessionId);
    }

    @Override
    public void onRequestPredictionUpdate(AppPredictionSessionId sessionId) {
        Integer count = mDrawerSessions.get(sessionId);
        if (count == null || !LauncherOptions.isMostUsedEnabled(getContentResolver())) {
            updatePredictions(sessionId, Collections.emptyList());
            return;
        }
        mExecutor.execute(() -> updatePredictions(sessionId, findMostUsed(count)));
    }

    @Override
    public void onSortAppTargets(AppPredictionSessionId sessionId, List<AppTarget> targets,
            CancellationSignal cancellationSignal, Consumer<List<AppTarget>> callback) {
        callback.accept(Collections.emptyList());
    }

    @Override
    public void onAppTargetEvent(AppPredictionSessionId sessionId, AppTargetEvent event) {}

    @Override
    public void onLaunchLocationShown(AppPredictionSessionId sessionId, String launchLocation,
            List<AppTargetId> targetIds) {}

    @Override
    public void onDestroy() {
        mExecutor.shutdown();
        super.onDestroy();
    }

    private List<AppTarget> findMostUsed(int count) {
        List<AppTarget> targets = new ArrayList<>();
        try {
            long now = System.currentTimeMillis();
            List<AppUsage> usages = new ArrayList<>();
            for (UsageStats stats : getSystemService(UsageStatsManager.class)
                    .queryAndAggregateUsageStats(now - PERIOD.toMillis(), now).values()) {
                usages.add(new AppUsage(stats.getPackageName(), stats.getAppLaunchCount(),
                        stats.getTotalTimeInForeground()));
            }

            LauncherApps launcherApps = getSystemService(LauncherApps.class);
            UserHandle user = Process.myUserHandle();
            for (AppUsage usage : AppUsage.rank(usages)) {
                if (targets.size() >= count) {
                    break;
                }
                // Empty for removed or disabled apps, and for those without an icon.
                List<LauncherActivityInfo> activities =
                        launcherApps.getActivityList(usage.packageName(), user);
                if (!activities.isEmpty()) {
                    String className = activities.get(0).getComponentName().getClassName();
                    targets.add(new AppTarget.Builder(new AppTargetId(
                            "app:" + usage.packageName()), usage.packageName(), user)
                            .setClassName(className)
                            .build());
                }
            }
        } catch (RuntimeException e) {
            // Suggestions are optional, so the drawer just has no row this time.
            Log.e(TAG, "Could not read the most used apps", e);
        }
        return targets;
    }
}
