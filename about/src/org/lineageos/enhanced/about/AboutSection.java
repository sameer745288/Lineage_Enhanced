/*
 * SPDX-FileCopyrightText: 2026 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.about;

import java.util.List;

/**
 * Detail pages of About phone. Every stock preference stays on the same screen. A page shows its
 * categories and hides the rest. No Android types, so it runs in host tests.
 */
enum AboutSection {
    SIM("sim", List.of("basic_info_category", "enhanced_sim_category"),
            List.of("phone_number", "sim_status")),
    IDENTIFIERS("identifiers", List.of("device_detail_category", "device_identifiers_category"),
            List.of("imei_info", "eid_info", "wifi_ip_address",
                    "saved_accesspoints_wifi_mac_address", "wifi_mac_address", "bt_address",
                    "fcc_equipment_id")),
    SOFTWARE("software", List.of("enhanced_software_category", "enhanced_more_category"),
            List.of("firmware_version", "lineage_os_version", "build_number", "up_time")),
    LEGAL("legal", List.of("legal_category"),
            List.of("legal_container", "regulatory_info", "safety_info", "manual",
                    "device_feedback")),
    DEVICE("device", List.of("enhanced_device_category"), List.of());

    /** Value of the {@code about_section} fragment argument. */
    final String id;
    final List<String> categories;
    private final List<String> mKeyPrefixes;

    AboutSection(String id, List<String> categories, List<String> keyPrefixes) {
        this.id = id;
        this.categories = categories;
        mKeyPrefixes = keyPrefixes;
    }

    static AboutSection fromId(String id) {
        for (AboutSection section : values()) {
            if (section.id.equals(id)) return section;
        }
        return SOFTWARE;
    }

    /**
     * Page of a preference that search or a deep link asks for, or null when it is on the home
     * page. Keys of SIM slots end with their number, so prefixes match.
     */
    static AboutSection forPreference(String key) {
        if (key == null) return null;
        for (AboutSection section : values()) {
            for (String prefix : section.mKeyPrefixes) {
                if (key.startsWith(prefix)) return section;
            }
        }
        return null;
    }
}
