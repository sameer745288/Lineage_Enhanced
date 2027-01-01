/*
 * SPDX-FileCopyrightText: 2027 sameer745288
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.enhanced.updater

/** Everything that the page shows about the updates right now. */
data class UpdatesPage(
    val title: String,
    val detail: String,
    /** How far the moon is on its way, from 0 to 100. Without it, the moon circles the planet. */
    val orbit: Float? = null,
    /** The large number next to the title */
    val percent: Int? = null,
    val primary: PageButton,
    val secondary: PageButton? = null,
    val isNewBuild: Boolean = false,
    val buildDate: String,
    val securityPatch: String,
    /** A new check, and what can be done with the file of this update */
    val extras: List<PageRow> = emptyList(),
    /** The builds that are not on the page. A tap shows them. */
    val others: List<PageRow> = emptyList(),
)

data class PageButton(
    val label: String,
    val enabled: Boolean = true,
    /** For a button that stops something instead of moving it forward */
    val quiet: Boolean = false,
    val onClick: () -> Unit,
)

data class PageRow(
    val title: String,
    val summary: String = "",
    val kind: Kind = Kind.BUILD,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
) {
    enum class Kind { BUILD, CHECK, EXPORT, DELETE }
}
