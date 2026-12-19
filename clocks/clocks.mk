#
# SPDX-FileCopyrightText: 2026 sameer745288
# SPDX-License-Identifier: Apache-2.0
#
# Pixel lock screen clocks. The Google files are not in Git, clocks/setup_clocks.py creates them.

ifeq ($(wildcard vendor/Lineage_Enhanced/clocks/prebuilts/files.mk),)
$(error Pixel clocks are missing. Run "vendor/Lineage_Enhanced/clocks/setup_clocks.py import", or set LINEAGE_ENHANCED_CLOCKS := false)
endif

include vendor/Lineage_Enhanced/clocks/prebuilts/files.mk

PRODUCT_PACKAGES += \
    LineageEnhancedClocksOverlay
