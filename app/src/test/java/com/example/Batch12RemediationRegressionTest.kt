package com.example

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Batch12RemediationRegressionTest {

    @Test
    fun buyerHandoverDocsAndTemplatesAreCompleteAndConsistent() {
        val docs = listOf(
            "BUYER_SETUP_GUIDE.md",
            "FIREBASE_BUYER_SETUP.md",
            "SUPABASE_BUYER_SETUP.md",
            "RELEASE_SIGNING_GUIDE.md",
            "SECURITY_DEPLOYMENT_GUIDE.md",
            "BACKEND_HANDOVER_CHECKLIST.md",
            "backend-config.example.properties",
            "backend-config.properties",
        )
        docs.forEach { rel ->
            val file = resolveWorkspaceFile(rel)
            assertTrue("Expected handover document $rel to exist and be non-empty", file.exists() && file.readText().isNotBlank())
        }

        val releaseGuide = resolveWorkspaceFile("RELEASE_SIGNING_GUIDE.md").readText()
        assertFalse("Duplicated outputs/outputs path must not remain", releaseGuide.contains("outputs/outputs/"))
        assertTrue(releaseGuide.contains("app/build/outputs/apk/release/app-release.apk"))

        val firebaseGuide = resolveWorkspaceFile("FIREBASE_BUYER_SETUP.md").readText()
        assertTrue(firebaseGuide.contains("FIREBASE_APPCHECK_DEBUG_TOKEN"))

        val envExample = resolveWorkspaceFile(".env.example").readText()
        assertFalse(envExample.contains("SUPABASE_SERVICE_ROLE_KEY"))
        assertFalse(envExample.contains("sb_secret_"))
        assertFalse(envExample.contains("METERED_API_KEY"))

        val backendPropLines = resolveWorkspaceFile("backend-config.properties").readLines()
            .filter { line -> line.trim().let { it.isNotEmpty() && !it.startsWith("#") } }
        assertTrue(backendPropLines.any { it.contains("SUPABASE_URL=https://fdljfaohfwlqdcroxpen.supabase.co") })
        assertFalse(backendPropLines.any { it.contains("sb_secret_") })
        assertFalse(backendPropLines.any { it.contains("SUPABASE_SERVICE_ROLE_KEY") })
    }

    @Test
    fun releaseProguardAndBackupExclusionRulesAreComplete() {
        val proguard = resolveWorkspaceFile("app/proguard-rules.pro").readText()
        assertTrue(proguard.contains("-keep class com.example.data.model.**"))
        assertTrue(proguard.contains("-keep class com.example.data.webrtc.**"))
        assertTrue(proguard.contains("-keep class org.webrtc.**"))
        assertTrue(proguard.contains("-keep class com.example.data.ai.**"))
        assertTrue(proguard.contains("-keep class com.google.firebase.appcheck.**"))
        assertTrue(proguard.contains("-keep class com.google.firebase.ai.**"))
        assertTrue(proguard.contains("-keep class androidx.credentials.**"))
        assertTrue(proguard.contains("-keep class com.example.data.work.**"))

        val backupRules = resolveWorkspaceFile("app/src/main/res/xml/backup_rules.xml").readText()
        assertTrue(backupRules.contains("wesal_session_prefs.preferences_pb"))
        assertTrue(backupRules.contains("sharedpref"))

        val extractionRules = resolveWorkspaceFile("app/src/main/res/xml/data_extraction_rules.xml").readText()
        assertTrue(extractionRules.contains("wesal_session_prefs.preferences_pb"))
        assertTrue(extractionRules.contains("sharedpref"))
    }

    private fun resolveWorkspaceFile(relativePath: String): File {
        val direct = File(relativePath)
        if (direct.exists()) return direct
        val parent = File("..", relativePath)
        if (parent.exists()) return parent
        error("Could not locate $relativePath from ${File(".").absolutePath}")
    }
}
