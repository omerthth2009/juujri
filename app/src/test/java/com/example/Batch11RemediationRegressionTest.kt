package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.i18n.AppLocaleHelper
import com.example.data.ai.AiRepository
import com.example.data.ai.SmartAiRepository
import com.example.data.ai.SmartThreadToolsResult
import com.example.data.model.Message
import com.example.data.preferences.AppLanguage
import com.example.ui.viewmodel.chatroom.ChatRoomAiCoordinator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Batch11RemediationRegressionTest {

    @Test
    fun b11_unusedHazeMaterialsOmittedAndActiveDepsPreserved() {
        val gradleText = resolveWorkspaceFile("app/build.gradle.kts").readText()
        assertFalse(
            "Unused haze-materials dependency should remain commented out",
            gradleText.lines().any { line ->
                val trimmed = line.trim()
                !trimmed.startsWith("//") && trimmed.contains("libs.haze.materials")
            },
        )
        assertTrue(gradleText.contains("implementation(libs.firebase.ai)"))
        assertTrue(gradleText.contains("implementation(libs.lottie.compose)"))
        assertTrue(gradleText.contains("implementation(libs.telephoto.zoomable.image.coil)"))
        assertTrue(gradleText.contains("implementation(libs.androidx.biometric)"))
    }

    @Test
    fun d09_smartAiRepositoryParsingErrorMappingAndAppCheckCommit() {
        // Truncated JSON object must not leak raw JSON braces into summary UI
        val truncated = SmartAiRepository.parseThreadToolsJson("""{"summary":"ملخص ناقص""")
        assertEquals("", truncated.summary)

        // Plain text fallback preserved
        val plain = SmartAiRepository.parseThreadToolsJson("ملخص نصي مباشر")
        assertEquals("ملخص نصي مباشر", plain.summary)

        // Meaningful Arabic error mapping without mock responses
        val appCheckMsg = SmartAiRepository.mapUserFacingError(
            IllegalStateException("HTTP 403 App Check token is invalid"),
            "fallback",
        )
        assertTrue(appCheckMsg.contains("App Check"))

        val appCheckSrc = resolveWorkspaceFile("app/src/main/java/com/example/data/ai/AppCheckInit.kt").readText()
        assertTrue("AppCheckInit must persist debug secret with synchronous commit()", appCheckSrc.contains(".commit()"))
        assertTrue("AppCheckInit must safely resolve recaptcha_site_key via getIdentifier", appCheckSrc.contains("getIdentifier"))
    }

    @Test
    fun d09_chatRoomAiCoordinatorPreservesCancellationException() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val cancellingRepo = SmartAiRepository(object : AiRepository {
            override suspend fun translateMessage(text: String, targetLanguageAr: String): String {
                delay(5_000)
                return "never"
            }

            override suspend fun summarizeSingleMessage(text: String): SmartThreadToolsResult {
                throw CancellationException("caller cancelled")
            }

            override suspend fun transcribeAudioNote(base64Audio: String): String = ""
            override suspend fun transcribeAudioBytes(bytes: ByteArray, mimeType: String): String = ""
            override suspend fun analyzeThread(messages: List<Message>, currentUserId: String): SmartThreadToolsResult {
                return SmartThreadToolsResult(summary = "ok")
            }
        })

        val coordinator = ChatRoomAiCoordinator(
            scope = scope,
            chatId = "c1",
            currentUserId = "u1",
            smartAiRepository = cancellingRepo,
            aiFeaturesOptIn = MutableStateFlow(true),
            emitEvent = {},
        )

        coordinator.summarizeSingleMessage("مرحباً")
        // CancellationException must not be converted into UiState.Error
        assertEquals(null, coordinator.smartToolsState.value?.let {
            if (it is com.example.data.model.UiState.Error) it.message else null
        })
        scope.coroutineContext[Job]?.cancel()
        scope.cancel()
    }

    @Test
    fun e06_localeResourcesAlignedAndSyncPersistenceWorks() {
        val arNames = parseStringNames(resolveWorkspaceFile("app/src/main/res/values/strings.xml"))
        val enNames = parseStringNames(resolveWorkspaceFile("app/src/main/res/values-en/strings.xml"))
        assertEquals("Arabic and English string resource keys must match 1:1", arNames, enNames)

        val localesConfig = resolveWorkspaceFile("app/src/main/res/xml/locales_config.xml").readText()
        assertTrue(localesConfig.contains("""android:name="ar""""))
        assertTrue(localesConfig.contains("""android:name="en""""))

        val manifest = resolveWorkspaceFile("app/src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("""android:localeConfig="@xml/locales_config""""))

        val context = ApplicationProvider.getApplicationContext<Context>()
        AppLocaleHelper.persistLanguageSync(context, AppLanguage.ENGLISH)
        assertEquals(AppLanguage.ENGLISH, AppLocaleHelper.readPersistedLanguage(context))
        AppLocaleHelper.persistLanguageSync(context, AppLanguage.ARABIC)
        assertEquals(AppLanguage.ARABIC, AppLocaleHelper.readPersistedLanguage(context))

        val aboutSrc = resolveWorkspaceFile("app/src/main/java/com/example/ui/screens/PrivacyStorageAboutScreens.kt").readText()
        val applyBlock = aboutSrc.substringAfter("fun applyLanguage(").substringBefore("AuroraGlassBackground")
        val syncIdx = applyBlock.indexOf("AppLocaleHelper.persistLanguageSync(")
        val recreateIdx = applyBlock.indexOf("act?.recreate()")
        assertTrue("syncIdx=$syncIdx recreateIdx=$recreateIdx", syncIdx >= 0 && recreateIdx > syncIdx)
    }

    private fun parseStringNames(file: File): Set<String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("string")
        return buildSet {
            for (i in 0 until nodes.length) {
                val item = nodes.item(i)
                val name = item.attributes?.getNamedItem("name")?.nodeValue
                if (!name.isNullOrBlank()) add(name)
            }
        }
    }

    private fun resolveWorkspaceFile(relativePath: String): File {
        val direct = File(relativePath)
        if (direct.exists()) return direct
        val parent = File("..", relativePath)
        if (parent.exists()) return parent
        error("Could not locate $relativePath from ${File(".").absolutePath}")
    }
}
