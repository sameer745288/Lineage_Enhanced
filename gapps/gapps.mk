#
# SPDX-FileCopyrightText: 2026 sameer745288
# SPDX-License-Identifier: Apache-2.0
#
# BiTGApps Core. The Google files are not in Git, gapps/setup_gapps.py creates them from the ZIP.

ifeq ($(wildcard vendor/Lineage_Enhanced/gapps/prebuilts/files.mk),)
$(error GApps files are missing. Run "vendor/Lineage_Enhanced/gapps/setup_gapps.py import <BiTGApps CORE ZIP>", or set LINEAGE_ENHANCED_GAPPS := false)
endif

include vendor/Lineage_Enhanced/gapps/prebuilts/files.mk

PRODUCT_COPY_FILES += \
    vendor/Lineage_Enhanced/gapps/permissions/privapp-permissions-gapps.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/permissions/privapp-permissions-gapps.xml
