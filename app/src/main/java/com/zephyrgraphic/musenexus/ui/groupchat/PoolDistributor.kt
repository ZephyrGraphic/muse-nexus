package com.zephyrgraphic.musenexus.ui.groupchat

import com.zephyrgraphic.musenexus.data.local.AccountEntity

/**
 * Pure-Kotlin prompt parser and round-robin distributor for POOL mode.
 */
object PoolDistributor {

    /** Splits multi-line raw input into trimmed non-blank prompts. */
    fun parsePrompts(raw: String): List<String> =
        raw.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    /**
     * Distributes [prompts] across [accounts] in round-robin order
     * (prompt i -> account i % accounts.size). Returns an empty list if
     * either input is empty.
     */
    fun assign(prompts: List<String>, accounts: List<AccountEntity>): List<BroadcastItem> {
        if (prompts.isEmpty() || accounts.isEmpty()) return emptyList()
        return prompts.mapIndexed { index, prompt ->
            BroadcastItem(
                account = accounts[index % accounts.size],
                promptText = prompt
            )
        }
    }
}
