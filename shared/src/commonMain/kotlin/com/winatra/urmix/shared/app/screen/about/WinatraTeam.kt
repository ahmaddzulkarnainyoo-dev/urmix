/*
 * SPDX-FileCopyrightText: 2026 NewPipe e.V. <https://newpipe-ev.de>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.winatra.urmix.shared.app.screen.about

data class WinatraTeamMember(
    val name: String,
    val instagramUrl: String? = null
)

object WinatraTeam {
    const val instagramUrl = "https://www.instagram.com/winatra.official?fqnt=cjl0d2w3YzJ2eGtw"
    const val telegramUrl = "https://t.me/+uUNOqxJOQz5hMGQ1"

    val projectLeaders = listOf(
        WinatraTeamMember(
            "@ahmddzlkrn",
            instagramUrl = "https://www.instagram.com/ahmddzlkrn?avpt=NG0yNGc5dWIxNHJk"
        ),
        WinatraTeamMember(
            "@imamyahyaaaaa",
            instagramUrl = "https://www.instagram.com/imamyahyaaaaa?dmpr=MTAxaWttNG5pdG5ybw=="
        )
    )

    val members = listOf("Ariel", "Raya", "Karlos", "Alan", "Chandra", "Levi")
        .map(::WinatraTeamMember)
}
