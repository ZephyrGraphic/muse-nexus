package com.zephyrgraphic.musenexus.engine

import com.zephyrgraphic.musenexus.data.local.AccountEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MentionRouterTest {

    private val accounts = listOf(
        AccountEntity(id = "1", displayName = "Akun", profileId = "p1"),
        AccountEntity(id = "2", displayName = "Akun Utama", profileId = "p2"),
        AccountEntity(id = "3", displayName = "Reviewer", profileId = "p3")
    )

    @Test
    fun resolvesMultiWordLongestMatchAndPreservesMentionOrder() {
        val targets = MentionRouter.resolveTargets(
            text = "Tolong @Reviewer cek dulu lalu @Akun Utama lanjutkan",
            candidates = accounts
        )
        assertEquals(listOf("3", "2"), targets.map { it.id })
    }

    @Test
    fun allTokenReturnsEveryoneExceptSelf() {
        val targets = MentionRouter.resolveTargets(
            text = "Halo @all tolong tanggapi ya",
            candidates = accounts,
            excludeAccountId = "1"
        )
        assertEquals(listOf("2", "3"), targets.map { it.id })
    }

    @Test
    fun ignoresEmailAddressesAndSelfMentions() {
        val targets = MentionRouter.resolveTargets(
            text = "Hubungi user@reviewer.com atau @Reviewer",
            candidates = accounts,
            excludeAccountId = "3"
        )
        assertTrue(targets.isEmpty())
    }

    @Test
    fun compactHandleWithoutSpaceMatchesMultiWordName() {
        val targets = MentionRouter.resolveTargets(
            text = "@AkunUtama silakan kerjakan",
            candidates = accounts
        )
        assertEquals(listOf("2"), targets.map { it.id })
    }

    @Test
    fun distinctMentionsOfBothPrefixAndFullNameStillMatchBoth() {
        val targets = MentionRouter.resolveTargets(
            text = "@Akun Utama berdiskusi dengan @Akun sekarang",
            candidates = accounts
        )
        assertEquals(listOf("2", "1"), targets.map { it.id })
    }
}
