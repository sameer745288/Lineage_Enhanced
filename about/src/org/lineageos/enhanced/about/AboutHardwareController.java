/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.about;

import android.content.Context;
import android.os.Build;

import com.android.settings.core.BasePreferenceController;

/** Rows that the dashboard adds to the stock hardware page. */
public class AboutHardwareController extends BasePreferenceController {

    public AboutHardwareController(Context context, String key) {
        super(context, key);
    }

    @Override
    public int getAvailabilityStatus() {
        return AVAILABLE;
    }

    @Override
    public CharSequence getSummary() {
        return switch (getPreferenceKey()) {
            case "enhanced_processor" -> AboutHardware.processor(mContext);
            case "enhanced_memory" -> AboutHardware.memory(mContext);
            default -> Build.DEVICE;
        };
    }
}
