package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.data.model.Chat
import com.example.data.model.ChatNotifMode
import com.example.data.model.Message
import com.example.data.model.ScheduleTimeValidator
import com.example.data.model.ScheduleValidationResult
import com.example.data.model.ScheduledMessage
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.FrostedGlassSurface
import com.example.ui.components.GlassGradientButton
import com.example.ui.components.formatTimeShort
import com.example.ui.theme.AppAccentPalette
import com.example.ui.theme.ObsidianInkPrimary
import com.example.ui.theme.AlabasterInkPrimary
import com.example.ui.theme.LocalWesalColors
import com.example.ui.theme.WallpaperPreset
import com.example.ui.theme.WesalDimens
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReplyThreadBottomSheet(
    rootMessage: Message,
    threadReplies: List<Message>,
    onSendThreadReply: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val glass = LocalWesalColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var replyText by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = glass.glassHigh,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = WesalDimens.MaxContentWidth)
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Rounded.Forum, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("سلسلة الردود", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("${threadReplies.size} ردود متصلة", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            FrostedGlassSurface(
                shape = RoundedCornerShape(18.dp),
                containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                elevation = 0.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(rootMessage.senderName, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    Text(
                        text = rootMessage.text.ifBlank { rootMessage.fileName ?: rootMessage.pollQuestion ?: "رسالة وسائط" },
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (threadReplies.isEmpty()) {
                EmptyStatePanel(
                    icon = Icons.Rounded.Forum,
                    title = "لا توجد ردود في هذه السلسلة بعد",
                    subtitle = "اكتب أول رد أدناه لبدء نقاش منظم حول هذه الرسالة",
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(threadReplies, key = { it.id }) { reply ->
                        FrostedGlassSurface(
                            shape = RoundedCornerShape(WesalDimens.RadiusMd),
                            containerColor = glass.glassMedium,
                            elevation = 0.dp,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(reply.senderName, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                    Text(formatTimeShort(reply.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(
                                    text = reply.text.ifBlank { reply.fileName ?: "مرفق" },
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = replyText,
                    onValueChange = { replyText = it },
                    placeholder = { Text("اكتب رداً داخل السلسلة…") },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("thread_reply_input"),
                )
                IconButton(
                    onClick = {
                        val clean = replyText.trim()
                        if (clean.isNotEmpty()) {
                            onSendThreadReply(clean)
                            replyText = ""
                        }
                    },
                    enabled = replyText.isNotBlank(),
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "إرسال الرد", tint = Color.White)
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@Composable
fun EditHistoryDialog(
    message: Message,
    onDismiss: () -> Unit,
) {
    val glass = LocalWesalColors.current
    Dialog(onDismissRequest = onDismiss) {
        FrostedGlassSurface(
            shape = RoundedCornerShape(WesalDimens.RadiusLg),
            containerColor = glass.glassHigh,
            elevation = 0.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Rounded.History, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(21.dp))
                    Text("سجل التعديلات", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                HorizontalDivider(color = glass.glassBorderSubtle.copy(alpha = 0.35f), thickness = WesalDimens.DividerThickness)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                            Text("النسخة الحالية", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(message.text, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    message.editHistory.reversed().forEachIndexed { idx, oldVersion ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = glass.glassMedium,
                        ) {
                            Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                                Text("نسخة سابقة #${message.editHistory.size - idx}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(oldVersion, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                    Text("إغلاق")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleMessageDialog(
    initialText: String,
    onSchedule: (text: String, triggerAtMillis: Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val glass = LocalWesalColors.current
    var msgText by remember { mutableStateOf(initialText) }
    val options = remember {
        listOf(
            "بعد 15 دقيقة" to 15 * 60_000L,
            "بعد ساعة واحدة" to 60 * 60_000L,
            "بعد 3 ساعات" to 3 * 60 * 60_000L,
            "غداً في نفس الوقت" to 24 * 60 * 60_000L,
        )
    }
    var selectedDelayMs by remember { mutableLongStateOf(options.first().second) }
    var useCustomDateTime by remember { mutableStateOf(false) }
    var customTriggerAtMillis by remember { mutableLongStateOf(System.currentTimeMillis() + 3_600_000L) }
    var validationError by remember { mutableStateOf<String?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    val previewFmt = remember { SimpleDateFormat("EEE d MMM • hh:mm a", Locale.forLanguageTag("ar")) }

    Dialog(onDismissRequest = onDismiss) {
        FrostedGlassSurface(
            shape = RoundedCornerShape(WesalDimens.RadiusLg),
            containerColor = glass.glassHigh,
            elevation = 0.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Rounded.Schedule, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(21.dp))
                    Text("جدولة الرسالة", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                OutlinedTextField(
                    value = msgText,
                    onValueChange = { msgText = it },
                    label = { Text("نص الرسالة") },
                    maxLines = 4,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("موعد الإرسال", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                options.forEach { (label, delayMs) ->
                    val selected = !useCustomDateTime && selectedDelayMs == delayMs
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else glass.glassMedium,
                        border = if (selected) BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary) else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                useCustomDateTime = false
                                selectedDelayMs = delayMs
                                validationError = null
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            if (selected) Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        }
                    }
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (useCustomDateTime) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else glass.glassMedium,
                    border = if (useCustomDateTime) BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary) else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            validationError = null
                            showDatePicker = true
                        }
                        .testTag("schedule_custom_datetime_button"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CalendarMonth,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Column {
                                Text("اختيار تاريخ ووقت مخصص", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                                if (useCustomDateTime) {
                                    Text(
                                        text = previewFmt.format(Date(customTriggerAtMillis)),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                        if (useCustomDateTime) {
                            Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                if (!validationError.isNullOrBlank()) {
                    Text(
                        text = validationError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) { Text("إلغاء") }
                    Spacer(modifier = Modifier.width(8.dp))
                    GlassGradientButton(
                        text = "جدولة الآن",
                        icon = Icons.Rounded.Schedule,
                        enabled = msgText.isNotBlank(),
                        onClick = {
                            val triggerMs = if (useCustomDateTime) customTriggerAtMillis else System.currentTimeMillis() + selectedDelayMs
                            when (val check = ScheduleTimeValidator.validateFutureTime(triggerMs)) {
                                is ScheduleValidationResult.Valid -> {
                                    onSchedule(msgText.trim(), triggerMs)
                                    onDismiss()
                                }
                                is ScheduleValidationResult.Invalid -> {
                                    validationError = check.message
                                }
                            }
                        },
                        modifier = Modifier.testTag("confirm_schedule_message_button"),
                    )
                }
            }
        }
    }

    if (showDatePicker || showTimePicker) {
        ScheduleDateTimePickersHost(
            initialMillis = customTriggerAtMillis,
            showDatePicker = showDatePicker,
            showTimePicker = showTimePicker,
            onDatePicked = { dateUtcMillis ->
                val baseCal = Calendar.getInstance().apply { timeInMillis = customTriggerAtMillis }
                val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = dateUtcMillis }
                baseCal.set(
                    utcCal.get(Calendar.YEAR),
                    utcCal.get(Calendar.MONTH),
                    utcCal.get(Calendar.DAY_OF_MONTH),
                )
                customTriggerAtMillis = baseCal.timeInMillis
                showDatePicker = false
                showTimePicker = true
            },
            onTimePicked = { hour, minute ->
                val cal = Calendar.getInstance().apply {
                    timeInMillis = customTriggerAtMillis
                    set(Calendar.HOUR_OF_DAY, hour)
                    set(Calendar.MINUTE, minute)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                customTriggerAtMillis = cal.timeInMillis
                useCustomDateTime = true
                showTimePicker = false
                when (val check = ScheduleTimeValidator.validateFutureTime(customTriggerAtMillis)) {
                    is ScheduleValidationResult.Valid -> validationError = null
                    is ScheduleValidationResult.Invalid -> validationError = check.message
                }
            },
            onDismissDate = { showDatePicker = false },
            onDismissTime = { showTimePicker = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduledQueueSheet(
    scheduledMessages: List<ScheduledMessage>,
    onCancel: (String) -> Unit,
    onSendNow: (ScheduledMessage) -> Unit,
    onDismiss: () -> Unit,
) {
    val glass = LocalWesalColors.current
    val fmt = remember { SimpleDateFormat("dd MMM • hh:mm a", Locale.forLanguageTag("ar")) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = glass.glassHigh,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = WesalDimens.MaxContentWidth)
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Rounded.Schedule, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                Text("الرسائل المجدولة (${scheduledMessages.size})", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            if (scheduledMessages.isEmpty()) {
                EmptyStatePanel(
                    icon = Icons.Rounded.Schedule,
                    title = "لا توجد رسائل مجدولة",
                    subtitle = "اكتب رسالة واضغط على أيقونة الساعة بجانب الإرسال لجدولتها",
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(scheduledMessages, key = { it.id }) { item ->
                        FrostedGlassSurface(
                            shape = RoundedCornerShape(WesalDimens.RadiusLg),
                            containerColor = glass.glassMedium,
                            elevation = 0.dp,
                        ) {
                            Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(item.text, style = MaterialTheme.typography.bodyLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = fmt.format(Date(item.scheduledForMillis)),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        TextButton(
                                            onClick = { onSendNow(item) },
                                            modifier = Modifier.defaultMinSize(minHeight = WesalDimens.TouchMin),
                                        ) { Text("إرسال الآن") }
                                        IconButton(
                                            onClick = { onCancel(item.id) },
                                            modifier = Modifier.size(WesalDimens.TouchMin),
                                        ) {
                                            Icon(Icons.Rounded.Delete, contentDescription = "إلغاء الجدولة", tint = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ChatCustomizationAndDisappearSheet(
    chat: Chat,
    currentWallpaper: WallpaperPreset?,
    currentAccent: AppAccentPalette?,
    currentNotifMode: ChatNotifMode,
    canEditDisappear: Boolean,
    onSelectWallpaper: (WallpaperPreset?) -> Unit,
    onSelectAccent: (AppAccentPalette?) -> Unit,
    onSelectNotifMode: (ChatNotifMode, Int) -> Unit,
    onSelectDisappearSeconds: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val glass = LocalWesalColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val disappearOptions = listOf(
        "إيقاف" to 0L,
        "ساعة" to 3_600L,
        "24 ساعة" to 86_400L,
        "7 أيام" to 604_800L,
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = glass.glassHigh,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = WesalDimens.MaxContentWidth)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                Text("تخصيص الدردشة والخصوصية", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.Timer, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Text("الرسائل ذاتية الاختفاء", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    disappearOptions.forEach { (label, secs) ->
                        val selected = chat.disappearAfterSeconds == secs
                        Surface(
                            shape = RoundedCornerShape(WesalDimens.RadiusMd),
                            color = if (selected) MaterialTheme.colorScheme.primary else glass.glassMedium,
                            modifier = Modifier
                                .defaultMinSize(minHeight = WesalDimens.TouchMin)
                                .clip(RoundedCornerShape(WesalDimens.RadiusMd))
                                .clickable(enabled = canEditDisappear) { onSelectDisappearSeconds(secs) },
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = glass.glassBorderSubtle.copy(alpha = 0.35f), thickness = WesalDimens.DividerThickness)

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.NotificationsActive, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Text("إشعارات هذه المحادثة", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChatNotifMode.entries.forEach { mode ->
                        val selected = currentNotifMode == mode
                        Surface(
                            shape = RoundedCornerShape(WesalDimens.RadiusMd),
                            color = if (selected) MaterialTheme.colorScheme.primary else glass.glassMedium,
                            modifier = Modifier
                                .defaultMinSize(minHeight = WesalDimens.TouchMin)
                                .clip(RoundedCornerShape(WesalDimens.RadiusMd))
                                .clickable { onSelectNotifMode(mode, if (mode == ChatNotifMode.MUTED) 8 else 0) },
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = mode.labelAr,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = glass.glassBorderSubtle.copy(alpha = 0.25f))

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Text("خلفية ولوحة ألوان خاصة بالدردشة", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    }
                    if (currentWallpaper != null || currentAccent != null) {
                        TextButton(onClick = {
                            onSelectWallpaper(null)
                            onSelectAccent(null)
                        }) { Text("افتراضي") }
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 2.dp)) {
                    items(WallpaperPreset.entries, key = { it.name }) { preset ->
                        val selected = currentWallpaper == preset
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = preset.primaryTint,
                            border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else glass.glassBorderSubtle),
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onSelectWallpaper(preset) },
                        ) {
                            Text(
                                text = preset.displayName,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (preset.isDarkWallpaper) ObsidianInkPrimary else AlabasterInkPrimary,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            )
                        }
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(vertical = 2.dp)) {
                    items(AppAccentPalette.entries, key = { it.name }) { pal ->
                        val selected = currentAccent == pal
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable { onSelectAccent(pal) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(pal.primary),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (selected) Icon(Icons.Rounded.Check, contentDescription = pal.displayName, tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            OutlinedButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                Text("تم")
            }
            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UnreadReminderSheet(
    onPickDelayMillis: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val glass = LocalWesalColors.current
    val delays = listOf(
        "تذكير بعد 15 دقيقة" to 15 * 60_000L,
        "تذكير بعد ساعة" to 60 * 60_000L,
        "تذكير غداً" to 24 * 60 * 60_000L,
    )
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var customMillis by remember { mutableLongStateOf(System.currentTimeMillis() + 3_600_000L) }
    var customError by remember { mutableStateOf<String?>(null) }

    Dialog(onDismissRequest = onDismiss) {
        FrostedGlassSurface(
            shape = RoundedCornerShape(WesalDimens.RadiusLg),
            containerColor = glass.glassHigh,
            elevation = 0.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Rounded.Alarm, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(21.dp))
                    Text("تذكير للرسالة", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                delays.forEach { (label, delayMs) ->
                    FrostedGlassSurface(
                        shape = RoundedCornerShape(WesalDimens.RadiusMd),
                        containerColor = glass.glassMedium,
                        elevation = 0.dp,
                        onClick = {
                            onPickDelayMillis(System.currentTimeMillis() + delayMs)
                            onDismiss()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = WesalDimens.TouchMin),
                    ) {
                        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(14.dp))
                    }
                }
                FrostedGlassSurface(
                    shape = RoundedCornerShape(WesalDimens.RadiusMd),
                    containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                    elevation = 0.dp,
                    onClick = {
                        customError = null
                        showDatePicker = true
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("reminder_custom_datetime_button"),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CalendarMonth,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = "اختيار تاريخ ووقت مخصص",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                if (!customError.isNullOrBlank()) {
                    Text(
                        text = customError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .align(Alignment.End)
                        .defaultMinSize(minHeight = 48.dp),
                ) { Text("إلغاء") }
            }
        }
    }

    if (showDatePicker || showTimePicker) {
        ScheduleDateTimePickersHost(
            initialMillis = customMillis,
            showDatePicker = showDatePicker,
            showTimePicker = showTimePicker,
            onDatePicked = { dateUtcMillis ->
                val baseCal = Calendar.getInstance().apply { timeInMillis = customMillis }
                val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = dateUtcMillis }
                baseCal.set(
                    utcCal.get(Calendar.YEAR),
                    utcCal.get(Calendar.MONTH),
                    utcCal.get(Calendar.DAY_OF_MONTH),
                )
                customMillis = baseCal.timeInMillis
                showDatePicker = false
                showTimePicker = true
            },
            onTimePicked = { hour, minute ->
                val cal = Calendar.getInstance().apply {
                    timeInMillis = customMillis
                    set(Calendar.HOUR_OF_DAY, hour)
                    set(Calendar.MINUTE, minute)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                customMillis = cal.timeInMillis
                showTimePicker = false
                when (val check = ScheduleTimeValidator.validateFutureTime(customMillis)) {
                    is ScheduleValidationResult.Valid -> {
                        onPickDelayMillis(customMillis)
                        onDismiss()
                    }
                    is ScheduleValidationResult.Invalid -> {
                        customError = check.message
                    }
                }
            },
            onDismissDate = { showDatePicker = false },
            onDismissTime = { showTimePicker = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleDateTimePickersHost(
    initialMillis: Long,
    showDatePicker: Boolean,
    showTimePicker: Boolean,
    onDatePicked: (Long) -> Unit,
    onTimePicked: (Int, Int) -> Unit,
    onDismissDate: () -> Unit,
    onDismissTime: () -> Unit,
) {
    if (showDatePicker) {
        val todayStartUtc = remember {
            val nowLocal = Calendar.getInstance()
            Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                clear()
                set(nowLocal.get(Calendar.YEAR), nowLocal.get(Calendar.MONTH), nowLocal.get(Calendar.DAY_OF_MONTH))
            }.timeInMillis
        }
        val dateState = rememberDatePickerState(
            initialSelectedDateMillis = maxOf(initialMillis, todayStartUtc),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcTimeMillis >= todayStartUtc
            },
        )
        DatePickerDialog(
            onDismissRequest = onDismissDate,
            confirmButton = {
                TextButton(
                    onClick = {
                        val picked = dateState.selectedDateMillis ?: todayStartUtc
                        onDatePicked(picked)
                    },
                ) { Text("التالي") }
            },
            dismissButton = {
                TextButton(onClick = onDismissDate) { Text("إلغاء") }
            },
        ) {
            DatePicker(state = dateState)
        }
    }

    if (showTimePicker) {
        val cal = remember(initialMillis) { Calendar.getInstance().apply { timeInMillis = initialMillis } }
        val timeState = rememberTimePickerState(
            initialHour = cal.get(Calendar.HOUR_OF_DAY),
            initialMinute = cal.get(Calendar.MINUTE),
            is24Hour = false,
        )
        AlertDialog(
            onDismissRequest = onDismissTime,
            title = { Text("تحديد الساعة") },
            text = { TimePicker(state = timeState) },
            confirmButton = {
                TextButton(onClick = { onTimePicked(timeState.hour, timeState.minute) }) {
                    Text("تأكيد")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissTime) {
                    Text("إلغاء")
                }
            },
        )
    }
}
