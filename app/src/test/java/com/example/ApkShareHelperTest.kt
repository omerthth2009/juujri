package com.example

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import com.example.data.media.ApkShareHelper
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ApkShareHelperTest {

    @Test
    fun `prepareShareableApkFile and buildOfficialApkShareIntent create FileProvider APK chooser`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()

        val fakeSourceApk = File(context.cacheDir, "fake_base.apk").apply {
            writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00))
        }
        context.applicationInfo.sourceDir = fakeSourceApk.absolutePath

        val preparedResult = ApkShareHelper.prepareShareableApkFile(context)
        assertTrue(preparedResult.isSuccess)
        val apkFile = preparedResult.getOrThrow()
        assertTrue(apkFile.exists())
        assertTrue(apkFile.name.startsWith("Wesal_v"))
        assertTrue(apkFile.name.endsWith(".apk"))
        assertEquals(fakeSourceApk.length(), apkFile.length())

        val chooserIntent = ApkShareHelper.buildOfficialApkShareIntent(context, apkFile)
        assertEquals(Intent.ACTION_CHOOSER, chooserIntent.action)
        assertTrue((chooserIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)

        @Suppress("DEPRECATION")
        val targetIntent: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            chooserIntent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        } else {
            chooserIntent.getParcelableExtra(Intent.EXTRA_INTENT)
        }
        assertNotNull(targetIntent)
        assertEquals(Intent.ACTION_SEND, targetIntent!!.action)
        assertEquals(ApkShareHelper.APK_MIME_TYPE, targetIntent.type)

        @Suppress("DEPRECATION")
        val streamUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            targetIntent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            targetIntent.getParcelableExtra(Intent.EXTRA_STREAM)
        }
        assertNotNull(streamUri)
        assertEquals("content", streamUri!!.scheme)
        assertEquals("${context.packageName}.fileprovider", streamUri.authority)
        assertTrue(streamUri.toString().endsWith(".apk"))
    }
}
