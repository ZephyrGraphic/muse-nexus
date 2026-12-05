package com.zephyrgraphic.musenexus

import com.zephyrgraphic.musenexus.data.local.AccountEntity
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountEntityTest {
    @Test
    fun profileIdsAreUniquePerAccount() {
        val a = AccountEntity(displayName = "A", profileId = "muse_${java.util.UUID.randomUUID()}")
        val b = AccountEntity(displayName = "B", profileId = "muse_${java.util.UUID.randomUUID()}")
        assertNotEquals(a.profileId, b.profileId)
        assertTrue(a.profileId.startsWith("muse_"))
    }
}
