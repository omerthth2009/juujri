package com.example

import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import com.example.data.media.MediaCompressor
import com.example.data.media.VoiceNoteManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Batch5RemediationRegressionTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var appContext: Context

    @Before
    fun setUp() {
        appContext = ApplicationProvider.getApplicationContext()
    }

    private fun readSource(relativePath: String): String {
        val candidates = listOf(
            File(relativePath),
            File("app/$relativePath"),
            File("../$relativePath"),
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Could not locate source file $relativePath from ${File(".").absolutePath}")
        return file.readText()
    }

    // --- A-09: Stream-copy EOF vs 0-byte read handling ---

    @Test
    fun a09_streamCopyWithCancellation_toleratesIntermediateZeroReadsUntilEof() {
        val payload = "Wesal-Batch5-ZeroRead-Tolerance-Payload".toByteArray()
        var chunkStep = 0
        val flakyStream = object : InputStream() {
            override fun read(): Int = throw UnsupportedOperationException("Buffer read expected")

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                return when (chunkStep++) {
                    0 -> {
                        val firstHalf = payload.size / 2
                        System.arraycopy(payload, 0, b, off, firstHalf)
                        firstHalf
                    }
                    1, 2, 3 -> 0 // Transient 0-byte reads must NOT be treated as EOF
                    4 -> {
                        val firstHalf = payload.size / 2
                        val rem = payload.size - firstHalf
                        System.arraycopy(payload, firstHalf, b, off, rem)
                        rem
                    }
                    else -> -1
                }
            }
        }

        val out = ByteArrayOutputStream()
        val copied = MediaCompressor.streamCopyWithCancellation(flakyStream, out)
        assertEquals(payload.size.toLong(), copied)
        assertArrayEquals(payload, out.toByteArray())
    }

    @Test(expected = IOException::class)
    fun a09_streamCopyWithCancellation_abortsOnInfiniteZeroReadStall() {
        val stalledStream = object : InputStream() {
            override fun read(): Int = 0
            override fun read(b: ByteArray, off: Int, len: Int): Int = 0
        }
        MediaCompressor.streamCopyWithCancellation(stalledStream, ByteArrayOutputStream())
    }

    @Test
    fun a09_chatMediaAndSupabaseStorage_doNotTreatZeroReadAsEof() {
        val chatMediaSrc = readSource("src/main/java/com/example/data/media/ChatMediaManager.kt")
        assertFalse(
            "ChatMediaManager must check read == -1 for EOF, not read <= 0",
            chatMediaSrc.contains("if (read <= 0) break"),
        )
        assertTrue(chatMediaSrc.contains("if (read == -1) break"))

        val storageSrc = readSource("src/main/java/com/example/data/media/SupabaseStorageRepository.kt")
        assertFalse(
            "SupabaseStorageRepository must check read == -1 for EOF, not read <= 0",
            storageSrc.contains("if (read <= 0) break"),
        )
        assertTrue(storageSrc.contains("if (read == -1) break"))
    }

    // --- A-10: Atomic file writes & destination preservation ---

    @Test
    fun a10_writeStreamAtomicallyToFile_preservesExistingDestinationWhenWriteFails() {
        val destFile = tempFolder.newFile("existing_media.mp4")
        val originalBytes = "ORIGINAL_GOOD_BYTES_12345".toByteArray()
        destFile.writeBytes(originalBytes)

        val res = MediaCompressor.writeStreamAtomicallyToFile(destFile) { out ->
            out.write("PARTIAL_CORRUPT".toByteArray())
            throw IOException("Simulated disk/network failure mid-write")
        }

        assertTrue(res.isFailure)
        assertTrue("Existing destination file must still exist after failed write", destFile.exists())
        assertArrayEquals(
            "Existing destination bytes must remain untouched when atomic write fails",
            originalBytes,
            destFile.readBytes(),
        )
        val leftoverTmps = destFile.parentFile?.listFiles { f -> f.name.endsWith(".tmp") }.orEmpty()
        assertTrue("Temp files must be cleaned up on write failure", leftoverTmps.isEmpty())
    }

    @Test
    fun a10_safeReplaceFile_preservesDestinationWhenTempMissingAndReplacesAtomicallyOnSuccess() {
        val dir = tempFolder.newFolder("atomic_replace")
        val destFile = File(dir, "target.jpg")
        destFile.writeBytes("OLD_GOOD".toByteArray())

        val missingTemp = File(dir, "missing.tmp")
        val missingRes = MediaCompressor.safeReplaceFile(missingTemp, destFile)
        assertTrue(missingRes.isFailure)
        assertEquals("OLD_GOOD", destFile.readText())

        val newTemp = File(dir, "new.tmp").apply { writeBytes("NEW_GOOD".toByteArray()) }
        val okRes = MediaCompressor.safeReplaceFile(newTemp, destFile)
        assertTrue(okRes.isSuccess)
        assertEquals("NEW_GOOD", destFile.readText())
        assertFalse("Temp file should no longer remain after replacement", newTemp.exists())
        assertTrue(
            "No backup file should remain after successful replacement",
            dir.listFiles { f -> f.name.endsWith(".bak") }.orEmpty().isEmpty(),
        )
    }

    @Test
    fun a10_apkShareAndStorage_neverDeleteDestinationBeforeReplacement() {
        val apkSrc = readSource("src/main/java/com/example/data/media/ApkShareHelper.kt")
        assertFalse(apkSrc.contains("targetFile.delete()"))
        assertTrue(apkSrc.contains("MediaCompressor.safeReplaceFile("))

        val storageSrc = readSource("src/main/java/com/example/data/media/SupabaseStorageRepository.kt")
        assertFalse(storageSrc.contains("if (destFile.exists()) destFile.delete()"))
        assertTrue(storageSrc.contains("MediaCompressor.safeReplaceFile("))
    }

    // --- A-11: Video trimming GOP/PTS alignment & no silent untrimmed fallback ---

    @Test
    fun a11_trimVideo_neverFallsBackToUntrimmedCopyOrEncodeWhenTrimRequested() {
        val mcSrc = readSource("src/main/java/com/example/data/media/MediaCompressor.kt")

        // 1) Must seek to previous sync frame and anchor basePtsUs on actual video sync sample
        assertTrue(mcSrc.contains("MediaExtractor.SEEK_TO_PREVIOUS_SYNC"))
        assertTrue(mcSrc.contains("var seenVideoSync = (videoSrcTrack == null)"))
        assertTrue(mcSrc.contains("val isSync = (sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0"))
        assertTrue(mcSrc.contains("basePtsUs = sampleTime"))
        assertTrue(mcSrc.contains("if (relPtsUs < 0L)"))

        // 2) trimVideoToFileWithThumb must fail if trimVideoUriToMp4 fails when needTrim is true
        val trimFileStart = mcSrc.indexOf("suspend fun trimVideoToFileWithThumb(")
        val trimFileEnd = mcSrc.indexOf("private fun mapExtractorFlagsToCodecFlags(", trimFileStart)
        val trimFileBody = mcSrc.substring(trimFileStart, trimFileEnd)
        assertTrue(trimFileBody.contains("if (trimResult.isFailure)"))
        assertTrue(trimFileBody.contains("return@withContext Result.failure("))
        val elseTrimStart = trimFileBody.indexOf("} else {\n            val trimResult")
        assertTrue(elseTrimStart >= 0)
        assertFalse(
            "Else branch when needTrim==true must not fall back to copyUriToTempMp4",
            trimFileBody.substring(elseTrimStart, trimFileBody.indexOf("if (!prepared")).contains("copyUriToTempMp4"),
        )

        // 3) trimVideoToClipAndEncode must propagate trimResult failure rather than encoding raw uri
        val trimClipStart = mcSrc.indexOf("suspend fun trimVideoToClipAndEncode(")
        val trimClipEnd = mcSrc.indexOf("internal fun queryUriDeclaredSizeBytes(", trimClipStart)
        val trimClipBody = mcSrc.substring(trimClipStart, trimClipEnd)
        assertTrue(trimClipBody.contains("trimVideoUriToMp4("))
        assertTrue(trimClipBody.contains(".getOrElse { err ->"))
        assertTrue(trimClipBody.contains("return@withContext Result.failure(err)"))
        // Ensure Uri.fromFile(trimmedFile) is encoded only after trim succeeds
        assertTrue(trimClipBody.contains("encodeVideoToBase64WithThumb(context, Uri.fromFile(trimmedFile))"))
    }

    @Test
    fun a11_trimVideoToFileWithThumb_failsCleanlyWhenNeedTrimCannotExtract() = runBlocking {
        // Point to a non-existent or invalid file URI with non-zero duration range -> cannot fall back
        val badFile = tempFolder.newFile("corrupt.mp4").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val result = MediaCompressor.trimVideoToFileWithThumb(
            context = appContext,
            uri = Uri.fromFile(badFile),
            startMs = 0L,
            endMs = 1000L,
        )
        assertTrue("Corrupt MP4 must return failure instead of copying corrupt file as success", result.isFailure)
    }

    // --- A-15, B-06, B-07: VoiceNoteManager max duration, off-main cleanup & streaming decode ---

    @Test
    fun a15_b06_voiceNoteManager_configuresMaxDurationListenersAndOffMainCleanup() {
        val voiceSrc = readSource("src/main/java/com/example/data/media/VoiceNoteManager.kt")
        assertTrue(voiceSrc.contains("MEDIA_RECORDER_INFO_MAX_DURATION_REACHED"))
        assertTrue(voiceSrc.contains("setOnInfoListener"))
        assertTrue(voiceSrc.contains("setOnErrorListener"))
        assertTrue(voiceSrc.contains("recordingFinalizing.compareAndSet(false, true)"))
        assertTrue(voiceSrc.contains("cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)"))
        assertTrue(voiceSrc.contains("releasePlayerOffMain("))
        assertTrue(voiceSrc.contains("deleteFileOffMain("))
        assertTrue(voiceSrc.contains("delay(if (isPlayingNow) 150L else 250L)"))
    }

    @Test
    fun b07_voiceNoteManager_streamDecodeBase64ToFile_decodesValidPayloadAndRejectsOversize() {
        val voiceManager = VoiceNoteManager(appContext)
        val rawAudio = ByteArray(4096) { idx -> (idx % 251).toByte() }
        val b64 = Base64.encodeToString(rawAudio, Base64.NO_WRAP)

        val outFile = File(tempFolder.newFolder("voice_decode"), "decoded.m4a")
        val decodeRes = voiceManager.streamDecodeBase64ToFile(b64, outFile)
        assertTrue(decodeRes.isSuccess)
        assertTrue(outFile.exists())
        assertArrayEquals(rawAudio, outFile.readBytes())

        // Empty input must fail without creating destination file
        val emptyTarget = File(outFile.parentFile, "empty.m4a")
        assertTrue(voiceManager.streamDecodeBase64ToFile("   ", emptyTarget).isFailure)
        assertFalse(emptyTarget.exists())

        // Verify export & ChatRoomViewModel use streaming decode (no Base64.decode whole-buffer heap load)
        val voiceSrc = readSource("src/main/java/com/example/data/media/VoiceNoteManager.kt")
        val exportStart = voiceSrc.indexOf("suspend fun exportVoiceNoteToDeviceAsync(")
        val exportEnd = voiceSrc.indexOf("fun exportVoiceNoteToDevice(", exportStart)
        val exportBody = voiceSrc.substring(exportStart, exportEnd)
        assertFalse(
            "exportVoiceNoteToDeviceAsync must stream from File instead of resolveAudioBytes",
            exportBody.contains("resolveAudioBytes("),
        )
        assertTrue(exportBody.contains("writeAudioStreamToDevice("))

        val vmSrc = readSource("src/main/java/com/example/ui/viewmodel/ChatRoomViewModel.kt")
        val sendVoiceIdx = vmSrc.indexOf("fun sendVoice(")
        val nextFunIdx = vmSrc.indexOf("fun sendVoiceFile(", sendVoiceIdx)
        val sendVoiceBody = vmSrc.substring(sendVoiceIdx, nextFunIdx)
        assertTrue(sendVoiceBody.contains("Base64InputStream("))
        assertTrue(sendVoiceBody.contains("MediaCompressor.writeStreamAtomicallyToFile("))
    }
}
