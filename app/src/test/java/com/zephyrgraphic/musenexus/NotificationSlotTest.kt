package com.zephyrgraphic.musenexus

import com.zephyrgraphic.musenexus.data.notify.NotificationHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationSlotTest {

    @Test
    fun slotIsStablePerAccount() {
        assertEquals(
            NotificationHelper.sessionNotificationId("account-aaa"),
            NotificationHelper.sessionNotificationId("account-aaa")
        )
    }

    @Test
    fun slotsDifferAcrossAccounts() {
        assertNotEquals(
            NotificationHelper.sessionNotificationId("account-aaa"),
            NotificationHelper.sessionNotificationId("account-bbb")
        )
    }

    @Test
    fun slotsStayInReservedRange() {
        repeat(50) { i ->
            val id = NotificationHelper.sessionNotificationId("account-$i")
            assertTrue(id in 2000..3023)
        }
    }
}
