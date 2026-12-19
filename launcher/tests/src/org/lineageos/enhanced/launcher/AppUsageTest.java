/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.launcher;

import static org.junit.Assert.assertEquals;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;

import java.util.List;

@RunWith(JUnit4.class)
public class AppUsageTest {

    @Test
    public void rank_sortsByLaunchesThenTime_andSkipsUnopenedApps() {
        AppUsage chat = new AppUsage("chat", 80, 1_000);
        AppUsage video = new AppUsage("video", 5, 90_000);
        AppUsage mail = new AppUsage("mail", 5, 2_000);
        AppUsage background = new AppUsage("background", 0, 500_000);

        assertEquals(List.of(chat, video, mail),
                AppUsage.rank(List.of(background, mail, video, chat)));
    }
}
