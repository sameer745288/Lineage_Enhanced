#
# SPDX-FileCopyrightText: 2026 sameer745288
# SPDX-License-Identifier: Apache-2.0
#
# Single entry point. Include it once from a product makefile:
#   $(call inherit-product, vendor/Lineage_Enhanced/lineage_enhanced.mk)

# Redesigned About phone. Set to false before the inclusion to build stock Settings.
LINEAGE_ENHANCED_ABOUT ?= true

ifeq ($(LINEAGE_ENHANCED_ABOUT),true)
PRODUCT_PACKAGES += \
    LineageEnhancedSettings
endif

# BiTGApps Core. Set to false before the inclusion to build without Google apps.
LINEAGE_ENHANCED_GAPPS ?= true

ifeq ($(LINEAGE_ENHANCED_GAPPS),true)
include vendor/Lineage_Enhanced/gapps/gapps.mk
endif

# Pixel lock screen clocks. Set to false before the inclusion to build without them.
LINEAGE_ENHANCED_CLOCKS ?= true

ifeq ($(LINEAGE_ENHANCED_CLOCKS),true)
include vendor/Lineage_Enhanced/clocks/clocks.mk
endif

# Home screen options and most used apps. Set to false before the inclusion to build without them.
LINEAGE_ENHANCED_LAUNCHER ?= true

ifeq ($(LINEAGE_ENHANCED_LAUNCHER),true)
include vendor/Lineage_Enhanced/launcher/launcher.mk
endif

# Live Bar on the lock screen. Set to false before the inclusion to keep the stock lock screen.
LINEAGE_ENHANCED_LIVEBAR ?= true

ifeq ($(LINEAGE_ENHANCED_LIVEBAR),true)
include vendor/Lineage_Enhanced/livebar/livebar.mk
endif

# Volume slider in Quick Settings. Set to false before the inclusion to build without it.
LINEAGE_ENHANCED_VOLUME ?= true

ifeq ($(LINEAGE_ENHANCED_VOLUME),true)
include vendor/Lineage_Enhanced/volume/volume.mk
endif

# Boot animation. Set to false before the inclusion to keep the LineageOS one.
LINEAGE_ENHANCED_BOOTANIMATION ?= true

ifeq ($(LINEAGE_ENHANCED_BOOTANIMATION),true)
TARGET_BOOTANIMATION := vendor/Lineage_Enhanced/bootanimation/bootanimation.zip
endif

# Recovery, fastbootd and sideload screens. Set to false before the inclusion to keep the LineageOS
# ones.
LINEAGE_ENHANCED_RECOVERY ?= true

ifeq ($(LINEAGE_ENHANCED_RECOVERY),true)
TARGET_RECOVERY_UI_LIB := librecovery_ui_lineage_enhanced
endif
