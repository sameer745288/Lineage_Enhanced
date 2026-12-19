/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.launcher;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** How much one app was used. */
record AppUsage(String packageName, int launches, long foregroundMillis) {

    /** Most opened first. The time in use decides between equals. */
    static List<AppUsage> rank(Iterable<AppUsage> usages) {
        List<AppUsage> ranked = new ArrayList<>();
        for (AppUsage usage : usages) {
            if (usage.launches > 0) {
                ranked.add(usage);
            }
        }
        ranked.sort(Comparator.comparingInt(AppUsage::launches)
                .thenComparingLong(AppUsage::foregroundMillis)
                .reversed());
        return ranked;
    }
}
