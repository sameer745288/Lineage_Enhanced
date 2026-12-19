/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.about;

import java.util.StringJoiner;

/** Text and number rules of the About phone page. No Android types, so it runs in host tests. */
final class AboutInfo {

    private AboutInfo() {}

    /** Joins the parts that the build reports, such as "24.0 · UNOFFICIAL · asteroids". */
    static String joinPresent(String... parts) {
        StringJoiner joiner = new StringJoiner(" · ");
        for (String part : parts) {
            if (part != null && !part.isBlank()) joiner.add(part.trim());
        }
        return joiner.toString();
    }

    /**
     * Name of the SoC that the system reports.
     *
     * @param names "model prefix|marketing name" entries
     */
    static String processorName(String model, String hardware, String[] names) {
        if (model == null || model.isBlank() || "unknown".equalsIgnoreCase(model)) return hardware;
        for (String entry : names) {
            int split = entry.indexOf('|');
            if (split > 0 && model.regionMatches(true, 0, entry, 0, split)) {
                return entry.substring(split + 1);
            }
        }
        return model;
    }

    /** Used share from 0 to 1. Unknown totals count as empty. */
    static float usedFraction(long usedBytes, long totalBytes) {
        if (totalBytes <= 0) return 0f;
        return Math.min(1f, Math.max(0f, (float) ((double) usedBytes / totalBytes)));
    }

    /** Filled meter segments. Only a really empty or full device shows an empty or full meter. */
    static int filledSegments(float fraction, int segments) {
        if (fraction <= 0f) return 0;
        if (fraction >= 1f) return segments;
        return Math.min(segments - 1, Math.max(1, Math.round(fraction * segments)));
    }
}
