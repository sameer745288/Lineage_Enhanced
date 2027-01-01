/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.about;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;

@RunWith(JUnit4.class)
public class AboutInfoTest {

    private static final String[] NAMES = {"SM7635|Snapdragon 7s Gen 3"};

    @Test
    public void versionSkipsMissingParts() {
        assertEquals("24.0 · asteroids", AboutInfo.joinPresent("24.0", "asteroids"));
        assertEquals("24.0 · asteroids", AboutInfo.joinPresent("24.0", "", null, " asteroids"));
        assertEquals("", AboutInfo.joinPresent());
    }

    @Test
    public void processorUsesTheReportedModel() {
        assertEquals("Snapdragon 7s Gen 3", AboutInfo.processorName("SM7635", "qcom", NAMES));
        assertEquals("Snapdragon 7s Gen 3", AboutInfo.processorName("sm7635-ab", "qcom", NAMES));
        assertEquals("SM8750", AboutInfo.processorName("SM8750", "qcom", NAMES));
        assertEquals("qcom", AboutInfo.processorName("unknown", "qcom", NAMES));
        assertEquals("qcom", AboutInfo.processorName(null, "qcom", NAMES));
    }

    @Test
    public void storageFractionStaysInRange() {
        assertEquals(0.5f, AboutInfo.usedFraction(128, 256), 0f);
        assertEquals(0f, AboutInfo.usedFraction(1, 0), 0f);
        assertEquals(1f, AboutInfo.usedFraction(300, 256), 0f);
        assertEquals(0f, AboutInfo.usedFraction(-5, 256), 0f);
    }

    @Test
    public void securityPatchShowsItsMonth() {
        assertEquals("October 2026",
                AboutInfo.patchMonth("2026-10-05", "MMMM yyyy", java.util.Locale.US));
        assertEquals("soon", AboutInfo.patchMonth("soon", "MMMM yyyy", java.util.Locale.US));
        assertEquals("2026-10-05", AboutInfo.patchMonth("2026-10-05", "b", java.util.Locale.US));
        assertEquals("", AboutInfo.patchMonth(null, "MMMM yyyy", java.util.Locale.US));
    }

    @Test
    public void searchKeysOpenTheirPage() {
        assertEquals(AboutSection.SIM, AboutSection.forPreference("phone_number1"));
        assertEquals(AboutSection.SIM, AboutSection.forPreference("sim_status2"));
        assertEquals(AboutSection.IDENTIFIERS, AboutSection.forPreference("imei_info1"));
        assertEquals(AboutSection.SOFTWARE, AboutSection.forPreference("build_number"));
        assertEquals(AboutSection.LEGAL, AboutSection.forPreference("legal_container"));
        assertNull(AboutSection.forPreference("device_name"));
        assertNull(AboutSection.forPreference(null));
    }

    @Test
    public void everySectionHasItsOwnIdAndCategories() {
        java.util.Set<String> categories = new java.util.HashSet<>();
        for (AboutSection section : AboutSection.values()) {
            assertEquals(section, AboutSection.fromId(section.id));
            for (String category : section.categories) {
                assertEquals(category, true, categories.add(category));
            }
        }
        assertEquals(AboutSection.SOFTWARE, AboutSection.fromId(null));
    }
}
