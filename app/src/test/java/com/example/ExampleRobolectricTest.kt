package com.example

import android.content.Context
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "ar")
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    assertEquals("وصال", context.getString(R.string.app_name))
    assertEquals("الدردشات", context.getString(R.string.tab_chats))
    assertEquals("التحديثات", context.getString(R.string.tab_status))
    assertEquals("المجتمعات", context.getString(R.string.tab_communities))
    assertEquals("المكالمات", context.getString(R.string.tab_calls))
    assertEquals("الإعدادات", context.getString(R.string.tab_settings))
  }

  @Test
  fun `read english strings when en locale is applied`() {
    val base = ApplicationProvider.getApplicationContext<Context>()
    val config = Configuration(base.resources.configuration).apply {
      setLocale(Locale.forLanguageTag("en"))
    }
    val enContext = base.createConfigurationContext(config)
    assertEquals("Wesal", enContext.getString(R.string.app_name))
    assertEquals("Chats", enContext.getString(R.string.tab_chats))
    assertEquals("Updates", enContext.getString(R.string.tab_status))
    assertEquals("Communities", enContext.getString(R.string.tab_communities))
    assertEquals("Calls", enContext.getString(R.string.tab_calls))
    assertEquals("Settings", enContext.getString(R.string.tab_settings))
    assertEquals("Photos", enContext.getString(R.string.media_tab_photos))
    assertEquals("Videos", enContext.getString(R.string.media_tab_videos))
    assertEquals("Files", enContext.getString(R.string.media_tab_files))
  }
}
