package com.lokeachess.app.data

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class LichessTokenStoreTest {

    @Test
    fun acceptsPlausibleToken() {
        assertNull(LichessTokenStore.validationError("abcdefghijklmnop"))
    }

    @Test
    fun rejectsBlankShortAndWhitespaceTokens() {
        assertNotNull(LichessTokenStore.validationError(""))
        assertNotNull(LichessTokenStore.validationError("short"))
        assertNotNull(LichessTokenStore.validationError("token with spaces"))
        assertNotNull(LichessTokenStore.validationError("token\nwith-newline"))
    }
}
