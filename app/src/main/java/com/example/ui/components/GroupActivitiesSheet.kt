package com.example.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.data.model.GroupActivity
import com.example.data.model.GroupActivityType
import com.example.data.model.RsvpResponse
import com.example.data.model.ScheduleTimeValidator
import com.example.data.model.ScheduleValidationResult
import com.example.data.model.UiState
import com.example.ui.screens.ScheduleDateTimePickersHost
import com.example.ui.theme.WesalDimens
import com.example.ui.theme.WesalThemeTokens
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupActivitiesBottomSheet(
    activitiesState: UiState<List<GroupActivity>>,
    currentUserId: String,
    isAdmin: Boolean,
    onCreateActivity: (GroupActivityType, String, String, Long?) -> Unit,
    onRsvp: (GroupActivity, RsvpResponse) -> Unit,
    onToggleTask: (GroupActivity) -> Unit,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val tokens = WesalThemeTokens.colors
    var selectedFilter by remember { mutableStateOf<GroupActivityType?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = tokens.surfaceElevated,
        contentColor = tokens.inkPrimary,
        shape = RoundedCornerShape(topStart = WesalDimens.RadiusXl, topEnd = WesalDimens.RadiusXl),
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = WesalDimens.MaxContentWidth)
                .fillMaxWidth()
                .padding(horizontal = WesalDimens.SheetPadding, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "أنشطة ومهام المجموعة",
                        style = MaterialTheme.typography.titleLarge,
                        color = tokens.inkPrimary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "تنسيق الفعاليات والإعلانات والمهام المشتركة",
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.inkSecondary,
                    )
                }
                WesalPrimaryButton(
                    text = "جديد",
                    icon = Icons.Rounded.Add,
                    onClick = { showCreateDialog = true },
                    modifier = Modifier.testTag("new_group_activity_button"),
                )
            }

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 2.dp),
            ) {
                item {
                    WesalFilterPill(
                        label = "الكل",
                        selected = selectedFilter == null,
                        onClick = { selectedFilter = null },
                    )
                }
                items(GroupActivityType.entries, key = { it.name }) { type ->
                    WesalFilterPill(
                        label = "${type.badgeEmoji} ${type.labelAr}",
                        selected = selectedFilter == type,
                        onClick = { selectedFilter = type },
                    )
                }
            }

            WesalStateContainer(
                state = activitiesState,
                loadingContent = {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = tokens.accentInk)
                    }
                },
                errorContent = { msg ->
                    EmptyStatePanel(
                        icon = Icons.Rounded.Event,
                        title = "تعذر تحميل الأنشطة",
                        subtitle = msg,
                        isError = true,
                    )
                },
            ) { allActivities ->
                val filtered = remember(allActivities, selectedFilter) {
                    if (selectedFilter == null) allActivities
                    else allActivities.filter { it.resolvedType() == selectedFilter }
                }
                if (filtered.isEmpty()) {
                    EmptyStatePanel(
                        icon = Icons.Rounded.TaskAlt,
                        title = "لا توجد أنشطة بعد",
                        subtitle = "أنشئ فعالية أو مهمة أو إعلاناً يظهر لجميع أعضاء المجموعة.",
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 16.dp),
                    ) {
                        items(filtered, key = { it.id }) { activity ->
                            GroupActivityCard(
                                activity = activity,
                                currentUserId = currentUserId,
                                canDelete = isAdmin || activity.creatorId == currentUserId,
                                onRsvp = { resp -> onRsvp(activity, resp) },
                                onToggleTask = { onToggleTask(activity) },
                                onDelete = { onDelete(activity.id) },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        CreateGroupActivityDialog(
            onCreate = { type, title, desc, scheduledAt ->
                onCreateActivity(type, title, desc, scheduledAt)
                showCreateDialog = false
            },
            onDismiss = { showCreateDialog = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GroupActivityCard(
    activity: GroupActivity,
    currentUserId: String,
    canDelete: Boolean,
    onRsvp: (RsvpResponse) -> Unit,
    onToggleTask: () -> Unit,
    onDelete: () -> Unit,
) {
    val tokens = WesalThemeTokens.colors
    val actType = activity.resolvedType()
    val tint = when (actType) {
        GroupActivityType.EVENT -> tokens.accentInk
        GroupActivityType.ANNOUNCEMENT -> tokens.statusWarning
        GroupActivityType.TASK -> tokens.statusInfo
    }
    val icon = when (actType) {
        GroupActivityType.EVENT -> Icons.Rounded.Event
        GroupActivityType.ANNOUNCEMENT -> Icons.Rounded.Campaign
        GroupActivityType.TASK -> Icons.Rounded.TaskAlt
    }

    WesalPanel(
        shape = RoundedCornerShape(WesalDimens.RadiusLg),
        containerColor = if (actType == GroupActivityType.ANNOUNCEMENT) {
            tokens.surfaceElevated
        } else {
            tokens.surfaceGrouped
        },
        borderColor = if (actType == GroupActivityType.ANNOUNCEMENT) {
            tint.copy(alpha = 0.30f)
        } else {
            tokens.borderHairline
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    WesalBadgePill(
                        text = actType.labelAr,
                        containerColor = tint.copy(alpha = 0.14f),
                        contentColor = tint,
                        icon = icon,
                    )
                    Text(
                        text = activity.creatorName,
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.inkMuted,
                    )
                }

                if (canDelete) {
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(WesalDimens.TouchMin),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "حذف النشاط",
                            tint = tokens.statusError,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            if (actType == GroupActivityType.TASK) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(WesalDimens.RadiusSm))
                        .clickable(onClick = onToggleTask)
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = if (activity.completed) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                        contentDescription = if (activity.completed) "مكتملة" else "تحديد كمكتملة",
                        tint = if (activity.completed) tokens.statusSuccess else tokens.accentInk,
                        modifier = Modifier.size(26.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activity.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            textDecoration = if (activity.completed) TextDecoration.LineThrough else null,
                            color = if (activity.completed) tokens.inkSecondary else tokens.inkPrimary,
                        )
                        if (!activity.description.isNullOrBlank()) {
                            Text(
                                text = activity.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.inkSecondary,
                            )
                        }
                    }
                }
                if (activity.completedBy.isNotEmpty()) {
                    Text(
                        text = if (activity.completed) "✓ أُنجزت المهمة" else "${activity.completedBy.size} مشاركاً تابع الإنجاز",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (activity.completed) tokens.statusSuccess else tokens.inkMuted,
                    )
                }
            } else {
                Text(
                    text = activity.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = tokens.inkPrimary,
                    fontWeight = FontWeight.SemiBold,
                )
                if (!activity.description.isNullOrBlank()) {
                    Text(
                        text = activity.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.inkSecondary,
                    )
                }
            }

            val sched = activity.scheduledAtMillis
            if (sched != null && sched > 0L) {
                val formattedDate = remember(sched) {
                    SimpleDateFormat("EEE d MMM • hh:mm a", Locale.forLanguageTag("ar")).format(Date(sched))
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(Icons.Rounded.Schedule, contentDescription = null, tint = tint, modifier = Modifier.size(15.dp))
                    Text(
                        text = formattedDate,
                        style = MaterialTheme.typography.labelMedium,
                        color = tint,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            if (actType == GroupActivityType.EVENT) {
                val myChoice = activity.rsvps[currentUserId]
                val goingCount = activity.rsvps.values.count { it == RsvpResponse.GOING.name }
                val maybeCount = activity.rsvps.values.count { it == RsvpResponse.MAYBE.name }
                val declinedCount = activity.rsvps.values.count { it == RsvpResponse.DECLINED.name }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RsvpResponse.entries.forEach { resp ->
                        val selected = myChoice == resp.name
                        val count = when (resp) {
                            RsvpResponse.GOING -> goingCount
                            RsvpResponse.MAYBE -> maybeCount
                            RsvpResponse.DECLINED -> declinedCount
                        }
                        WesalFilterPill(
                            label = if (count > 0) "${resp.labelAr} ($count)" else resp.labelAr,
                            selected = selected,
                            onClick = { onRsvp(resp) },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreateGroupActivityDialog(
    onCreate: (GroupActivityType, String, String, Long?) -> Unit,
    onDismiss: () -> Unit,
) {
    val tokens = WesalThemeTokens.colors
    var selectedType by remember { mutableStateOf(GroupActivityType.EVENT) }
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var scheduleOptionIndex by remember { mutableIntStateOf(0) }
    var useCustomEventTime by remember { mutableStateOf(false) }
    var customEventMillis by remember { mutableLongStateOf(System.currentTimeMillis() + 3_600_000L) }
    var eventTimeError by remember { mutableStateOf<String?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    val previewFmt = remember { SimpleDateFormat("EEE d MMM • hh:mm a", Locale.forLanguageTag("ar")) }

    val scheduleOptions = remember {
        listOf(
            "اليوم (+3 ساعات)" to 3L * 3_600_000L,
            "غداً نفس الوقت" to 24L * 3_600_000L,
            "بعد أسبوع" to 7L * 86_400_000L,
            "بدون وقت محدد" to 0L,
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.surfaceElevated,
        shape = RoundedCornerShape(WesalDimens.RadiusXl),
        title = {
            Text(
                text = "إضافة نشاط للمجموعة",
                style = MaterialTheme.typography.titleLarge,
                color = tokens.inkPrimary,
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GroupActivityType.entries.forEach { t ->
                        WesalFilterPill(
                            label = "${t.badgeEmoji} ${t.labelAr}",
                            selected = selectedType == t,
                            onClick = { selectedType = t },
                        )
                    }
                }

                WesalTextField(
                    value = title,
                    onValueChange = { title = it.take(100) },
                    label = "العنوان",
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("group_activity_title_input"),
                )

                WesalTextField(
                    value = description,
                    onValueChange = { description = it.take(400) },
                    label = "التفاصيل (اختياري)",
                    singleLine = false,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (selectedType == GroupActivityType.EVENT) {
                    Text(
                        text = "توقيت الفعالية",
                        style = MaterialTheme.typography.labelLarge,
                        color = tokens.inkPrimary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        scheduleOptions.forEachIndexed { idx, (label, _) ->
                            val sel = !useCustomEventTime && scheduleOptionIndex == idx
                            WesalFilterPill(
                                label = label,
                                selected = sel,
                                onClick = {
                                    useCustomEventTime = false
                                    scheduleOptionIndex = idx
                                    eventTimeError = null
                                },
                            )
                        }
                        WesalFilterPill(
                            label = if (useCustomEventTime) previewFmt.format(Date(customEventMillis)) else "📅 تاريخ ووقت مخصص",
                            selected = useCustomEventTime,
                            onClick = {
                                eventTimeError = null
                                showDatePicker = true
                            },
                            modifier = Modifier.testTag("group_event_custom_datetime_button"),
                        )
                    }
                    if (!eventTimeError.isNullOrBlank()) {
                        Text(
                            text = eventTimeError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.statusError,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank(),
                onClick = {
                    val deltaMs = scheduleOptions.getOrNull(scheduleOptionIndex)?.second ?: 0L
                    val scheduledAt = if (selectedType == GroupActivityType.EVENT) {
                        if (useCustomEventTime) {
                            when (val check = ScheduleTimeValidator.validateFutureTime(customEventMillis)) {
                                is ScheduleValidationResult.Valid -> customEventMillis
                                is ScheduleValidationResult.Invalid -> {
                                    eventTimeError = check.message
                                    return@TextButton
                                }
                            }
                        } else if (deltaMs > 0L) {
                            System.currentTimeMillis() + deltaMs
                        } else null
                    } else null
                    onCreate(selectedType, title.trim(), description.trim(), scheduledAt)
                },
                modifier = Modifier.testTag("create_group_activity_confirm"),
            ) {
                Text(
                    text = "نشر",
                    color = if (title.isNotBlank()) tokens.accentInk else tokens.inkDisabled,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إلغاء", color = tokens.inkSecondary)
            }
        },
    )

    if (showDatePicker || showTimePicker) {
        ScheduleDateTimePickersHost(
            initialMillis = customEventMillis,
            showDatePicker = showDatePicker,
            showTimePicker = showTimePicker,
            onDatePicked = { dateUtcMillis ->
                val baseCal = Calendar.getInstance().apply { timeInMillis = customEventMillis }
                val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = dateUtcMillis }
                baseCal.set(
                    utcCal.get(Calendar.YEAR),
                    utcCal.get(Calendar.MONTH),
                    utcCal.get(Calendar.DAY_OF_MONTH),
                )
                customEventMillis = baseCal.timeInMillis
                showDatePicker = false
                showTimePicker = true
            },
            onTimePicked = { hour, minute ->
                val cal = Calendar.getInstance().apply {
                    timeInMillis = customEventMillis
                    set(Calendar.HOUR_OF_DAY, hour)
                    set(Calendar.MINUTE, minute)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                customEventMillis = cal.timeInMillis
                useCustomEventTime = true
                showTimePicker = false
                when (val check = ScheduleTimeValidator.validateFutureTime(customEventMillis)) {
                    is ScheduleValidationResult.Valid -> eventTimeError = null
                    is ScheduleValidationResult.Invalid -> eventTimeError = check.message
                }
            },
            onDismissDate = { showDatePicker = false },
            onDismissTime = { showTimePicker = false },
        )
    }
}

