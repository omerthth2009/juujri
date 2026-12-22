package com.example

import com.example.data.model.PrivateUser
import com.example.data.model.UsernamePolicy
import com.example.data.model.UsernameValidationResult
import org.junit.Assert.*
import org.junit.Test

/**
 * Local JVM unit tests for Wesal username identity & deterministic DM helpers.
 */
class ExampleUnitTest {
    @Test
    fun `username normalization strips leading at-sign, trims whitespace, and lowercases key`() {
        assertEquals("Ahmed_Iraq", UsernamePolicy.normalizeInput("  @Ahmed_Iraq  "))
        assertEquals("ahmed_iraq", UsernamePolicy.normalizeKey("  @Ahmed_Iraq  "))
        assertEquals("baghdad_2026", UsernamePolicy.normalizeKey("BaGhDaD_2026"))
    }

    @Test
    fun `username validation enforces bounds, English letter requirement, and allowed characters`() {
        assertTrue(UsernamePolicy.validate("") is UsernameValidationResult.Invalid)
        assertTrue(UsernamePolicy.validate("ab") is UsernameValidationResult.Invalid)
        assertTrue(UsernamePolicy.validate("ali") is UsernameValidationResult.Invalid)
        assertTrue(UsernamePolicy.validateExisting("ali") is UsernameValidationResult.Valid)
        assertTrue(UsernamePolicy.validate("alix") is UsernameValidationResult.Valid)
        assertTrue(UsernamePolicy.validate("12345") is UsernameValidationResult.Invalid)
        assertTrue(UsernamePolicy.validate("_____") is UsernameValidationResult.Invalid)
        assertTrue(UsernamePolicy.validate("ahmed iraq") is UsernameValidationResult.Invalid)
        assertTrue(UsernamePolicy.validate("أحمد_عراق") is UsernameValidationResult.Invalid)
        assertTrue(UsernamePolicy.validate("a".repeat(31)) is UsernameValidationResult.Invalid)

        val valid = UsernamePolicy.validate("@Ahmed_Iraq99")
        assertTrue(valid is UsernameValidationResult.Valid)
        valid as UsernameValidationResult.Valid
        assertEquals("Ahmed_Iraq99", valid.username)
        assertEquals("ahmed_iraq99", valid.normalizedUsername)
    }

    @Test
    fun `looksLikeUsernameQuery recognizes at-prefixed queries and valid bare handles`() {
        assertFalse(UsernamePolicy.looksLikeUsernameQuery(""))
        assertFalse(UsernamePolicy.looksLikeUsernameQuery("@"))
        assertTrue(UsernamePolicy.looksLikeUsernameQuery("@ah"))
        assertTrue(UsernamePolicy.looksLikeUsernameQuery("ahmed_iraq"))
        assertFalse(UsernamePolicy.looksLikeUsernameQuery("مرحبا بك"))
    }

    @Test
    fun `directChatId is deterministic regardless of participant order and handles self-chat`() {
        val ab = UsernamePolicy.directChatId("uid_alpha", "uid_beta")
        val ba = UsernamePolicy.directChatId("uid_beta", "uid_alpha")
        assertEquals(ab, ba)
        assertEquals("uid_alpha_uid_beta", ab)
        assertEquals("uid_alpha_self", UsernamePolicy.directChatId("uid_alpha", "uid_alpha"))
    }

    @Test
    fun `privateUser hasClaimedUsername reflects claimed vs empty state`() {
        assertFalse(PrivateUser(uid = "u1").hasClaimedUsername())
        assertFalse(PrivateUser(uid = "u1", username = "ahmed_iraq", normalizedUsername = null).hasClaimedUsername())
        assertTrue(
            PrivateUser(
                uid = "u1",
                username = "Ahmed_Iraq",
                normalizedUsername = "ahmed_iraq",
            ).hasClaimedUsername()
        )
    }
}

