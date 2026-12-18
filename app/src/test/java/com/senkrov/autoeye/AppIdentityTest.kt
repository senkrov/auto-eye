package com.senkrov.autoeye

import org.junit.Assert.assertEquals
import org.junit.Test

class AppIdentityTest {

    @Test
    fun applicationIdentityMatchesShippedContract() {
        assertEquals("com.senkrov.autoeye", AppIdentity.APPLICATION_ID)
        assertEquals(34, AppIdentity.MIN_SDK)
        assertEquals(36, AppIdentity.TARGET_SDK)
    }
}
