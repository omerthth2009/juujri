package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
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
}
