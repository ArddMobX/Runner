package com.runner.app

import com.runner.app.util.ContactManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactManagerTest {

    @Test
    fun testNormalizePhoneNumber_russianFormats() {
        // Проверяем приведение российских 11-значных номеров (89..., 8800..., 8495...) к +7...
        assertEquals("+79991234567", ContactManager.normalizePhoneNumber("8 (999) 123-45-67"))
        assertEquals("+79991234567", ContactManager.normalizePhoneNumber("+7 (999) 123-45-67"))
        assertEquals("+79991234567", ContactManager.normalizePhoneNumber("89991234567"))
        assertEquals("+79991234567", ContactManager.normalizePhoneNumber("+79991234567"))
        assertEquals("+78005553535", ContactManager.normalizePhoneNumber("8 (800) 555-35-35"))
        assertEquals("+74951234567", ContactManager.normalizePhoneNumber("8-495-123-45-67"))
        // Международный префикс 810... не переписываем в +710...
        assertEquals("81012345678", ContactManager.normalizePhoneNumber("81012345678"))
    }

    @Test
    fun testNormalizePhoneNumber_stripsFormattingCharacters() {
        assertEquals("+79161112233", ContactManager.normalizePhoneNumber("+7 916 111 22 33"))
        assertEquals("+12125550199", ContactManager.normalizePhoneNumber("+1 (212) 555-0199"))
        assertEquals("*100#", ContactManager.normalizePhoneNumber("*100#"))
    }

    @Test
    fun testNormalizePhoneNumber_emptyAndSpecial() {
        assertEquals("", ContactManager.normalizePhoneNumber(""))
        assertEquals("", ContactManager.normalizePhoneNumber("   "))
        assertEquals("", ContactManager.normalizePhoneNumber("abc-def"))
    }

    @Test
    fun testIsUssdOrMmiCode() {
        assertTrue(ContactManager.isUssdOrMmiCode("*100#"))
        assertTrue(ContactManager.isUssdOrMmiCode("*21*+79991234567#"))
        assertTrue(ContactManager.isUssdOrMmiCode("*#06#"))
        assertTrue(ContactManager.isUssdOrMmiCode("#31#+79991234567"))
        assertFalse(ContactManager.isUssdOrMmiCode("+79991234567"))
        assertFalse(ContactManager.isUssdOrMmiCode("8 (800) 555-35-35"))
        assertFalse(ContactManager.isUssdOrMmiCode("112"))
        assertFalse(ContactManager.isUssdOrMmiCode(""))
    }
}
