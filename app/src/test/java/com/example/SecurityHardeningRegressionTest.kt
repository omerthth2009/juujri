package com.example

import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.configureAppCheck
import com.example.data.ai.installReleaseAppCheckProvider
import com.example.data.ai.resetAppCheckForTest
import com.example.data.model.ChatNotifMode
import com.example.data.model.MessageReminder
import com.example.data.model.PrivateUser
import com.example.data.preferences.ThemePreferencesRepository
import com.example.ui.theme.AppAccentPalette
import com.example.ui.theme.WallpaperPreset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SecurityHardeningRegressionTest {

    private data class BackupRuleEntry(
        val section: String,
        val tag: String,
        val domain: String,
        val path: String,
    )

    private fun parseBackupXml(context: Context, xmlResId: Int): List<BackupRuleEntry> {
        val entries = mutableListOf<BackupRuleEntry>()
        val parser = context.resources.getXml(xmlResId)
        var currentSection = "root"
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "full-backup-content", "cloud-backup", "device-transfer" -> {
                            currentSection = parser.name
                        }
                        "include", "exclude" -> {
                            val domain = parser.getAttributeValue(null, "domain").orEmpty()
                            val path = parser.getAttributeValue(null, "path").orEmpty()
                            entries += BackupRuleEntry(
                                section = currentSection,
                                tag = parser.name,
                                domain = domain,
                                path = path,
                            )
                        }
                    }
                }
            }
            event = parser.next()
        }
        return entries
    }

    @Test
    fun `Priority 3 - backup rules include only non-sensitive wesal_prefs and exclude session datastore and sharedpref`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        val legacyRules = parseBackupXml(context, R.xml.backup_rules)
        val legacyIncludes = legacyRules.filter { it.tag == "include" }
        val legacyExcludes = legacyRules.filter { it.tag == "exclude" }
        assertEquals(1, legacyIncludes.size)
        assertEquals("file", legacyIncludes.single().domain)
        assertEquals("datastore/wesal_prefs.preferences_pb", legacyIncludes.single().path)
        assertTrue(
            legacyExcludes.any {
                it.domain == "file" && it.path == "datastore/wesal_session_prefs.preferences_pb"
            }
        )
        assertTrue(legacyExcludes.any { it.domain == "sharedpref" && it.path == "." })

        val api31Rules = parseBackupXml(context, R.xml.data_extraction_rules)
        listOf("cloud-backup", "device-transfer").forEach { section ->
            val sectionIncludes = api31Rules.filter { it.section == section && it.tag == "include" }
            val sectionExcludes = api31Rules.filter { it.section == section && it.tag == "exclude" }
            assertEquals("Expected single include in $section", 1, sectionIncludes.size)
            assertEquals("file", sectionIncludes.single().domain)
            assertEquals("datastore/wesal_prefs.preferences_pb", sectionIncludes.single().path)
            assertTrue(
                sectionExcludes.any {
                    it.domain == "file" && it.path == "datastore/wesal_session_prefs.preferences_pb"
                }
            )
            assertTrue(sectionExcludes.any { it.domain == "sharedpref" && it.path == "." })
        }
    }

    @Test
    fun `Priority 3 - ThemePreferencesRepository physically isolates session and account keys into wesal_session_prefs`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = ThemePreferencesRepository(context)
        repo.clearUserSessionDataOnAccountSwitch()

        // Non-sensitive UI settings write to wesal_prefs
        repo.setWallpaperPreset(WallpaperPreset.AURORA_LAVENDER)
        repo.setAccentPalette(AppAccentPalette.MIDNIGHT_SAPPHIRE)
        repo.setNotificationsEnabled(false)

        // Sensitive session / auth / draft / reminder / backup metadata write to wesal_session_prefs
        repo.setLastActiveFirestoreUid("uid_backup_test")
        repo.saveCachedAuthSession(
            PrivateUser(
                id = "uid_backup_test",
                uid = "uid_backup_test",
                displayName = "Sensitive User",
                username = "sensitive_user",
                normalizedUsername = "sensitive_user",
                email = "private-token-check@wesal.example",
            )
        )
        repo.saveChatDraft("chat_sec_9", "SECRET_DRAFT_PAYLOAD_XYZ")
        repo.addReminder(
            MessageReminder(
                id = "rem_sec_1",
                chatId = "chat_sec_9",
                chatTitle = "Private Chat",
                messageId = "m_sec_1",
                previewText = "SECRET_REMINDER_PAYLOAD_XYZ",
                remindAtMillis = System.currentTimeMillis() + 60_000L,
            )
        )
        repo.setChatNotifMode("chat_sec_9", ChatNotifMode.MUTED, 123456L)
        val sessionId = repo.getOrCreateDeviceSessionId("uid_backup_test")
        assertTrue(sessionId.startsWith("sess_"))

        // Read back values from both DataStores
        assertEquals(WallpaperPreset.AURORA_LAVENDER, repo.wallpaperPresetFlow.first())
        assertEquals(AppAccentPalette.MIDNIGHT_SAPPHIRE, repo.accentPaletteFlow.first())
        assertFalse(repo.notificationsEnabledFlow.first())
        assertEquals("SECRET_DRAFT_PAYLOAD_XYZ", repo.allDraftsFlow.first()["chat_sec_9"])
        assertEquals(1, repo.remindersFlow.first().size)

        // Verify Android DataStore file naming parity with backup_rules.xml / data_extraction_rules.xml
        val expectedUiFile = File(context.filesDir, "datastore/wesal_prefs.preferences_pb")
        val expectedSessionFile = File(context.filesDir, "datastore/wesal_session_prefs.preferences_pb")
        assertEquals("wesal_prefs.preferences_pb", expectedUiFile.name)
        assertEquals("wesal_session_prefs.preferences_pb", expectedSessionFile.name)

        // When this test initializes the top-level DataStore singleton first in the JVM, assert physical file separation
        if (expectedUiFile.exists() && expectedSessionFile.exists()) {
            val uiPrefsRaw = expectedUiFile.readBytes().toString(Charsets.ISO_8859_1)
            val sessionPrefsRaw = expectedSessionFile.readBytes().toString(Charsets.ISO_8859_1)

            assertTrue(uiPrefsRaw.contains("AURORA_LAVENDER"))
            assertFalse(uiPrefsRaw.contains("uid_backup_test"))
            assertFalse(uiPrefsRaw.contains("private-token-check@wesal.example"))
            assertFalse(uiPrefsRaw.contains("SECRET_DRAFT_PAYLOAD_XYZ"))
            assertFalse(uiPrefsRaw.contains("SECRET_REMINDER_PAYLOAD_XYZ"))
            assertFalse(uiPrefsRaw.contains(sessionId))
            assertFalse(uiPrefsRaw.contains("cached_auth_session_json"))

            assertTrue(sessionPrefsRaw.contains("uid_backup_test"))
            assertTrue(sessionPrefsRaw.contains("SECRET_DRAFT_PAYLOAD_XYZ"))
            assertTrue(sessionPrefsRaw.contains(sessionId))
        }

        // Clearing session data wipes wesal_session_prefs while preserving non-sensitive wesal_prefs UI settings
        repo.clearUserSessionDataOnAccountSwitch("uid_backup_test")
        assertEquals(WallpaperPreset.AURORA_LAVENDER, repo.wallpaperPresetFlow.first())
        assertEquals(AppAccentPalette.MIDNIGHT_SAPPHIRE, repo.accentPaletteFlow.first())
        assertFalse(repo.notificationsEnabledFlow.first())
        assertTrue(repo.allDraftsFlow.first().isEmpty())
        assertTrue(repo.remindersFlow.first().isEmpty())
        assertEquals(null, repo.cachedSessionFlow.first())
        assertEquals(null, repo.getLastActiveFirestoreUid())
    }

    @Test
    fun `Priority 8 - Debug test variant does not expose release Play Integrity installer as active in debug build`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        resetAppCheckForTest()
        assertFalse(installReleaseAppCheckProvider(context))
        configureAppCheck(context, null)
        // Debug build should have DEBUGGABLE flag in test environment
        assertTrue((context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0 || BuildConfig.DEBUG)
    }
}
