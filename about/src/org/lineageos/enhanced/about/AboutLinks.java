/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.about;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.widget.Toast;

import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat;

final class AboutLinks {

    private AboutLinks() {}

    static void bindProfileChip(View chip) {
        chip.setOnClickListener(v -> openProfile(v.getContext()));
        describeClick(chip, chip.getContext().getString(R.string.about_open_profile));
    }

    static void describeClick(View view, CharSequence label) {
        ViewCompat.replaceAccessibilityAction(
                view, AccessibilityActionCompat.ACTION_CLICK, label, null);
    }

    private static void openProfile(Context context) {
        try {
            context.startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse(context.getString(R.string.about_author_url))));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(context, R.string.about_no_browser, Toast.LENGTH_SHORT).show();
        }
    }
}
