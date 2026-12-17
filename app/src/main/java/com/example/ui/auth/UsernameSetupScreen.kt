package com.example.ui.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.data.model.UsernameAvailability
import com.example.data.model.UsernamePolicy
import com.example.data.model.UsernameValidationResult
import com.example.ui.components.AuroraGlassBackground
import com.example.ui.components.WesalAvatar
import com.example.ui.components.WesalBannerTone
import com.example.ui.components.WesalLottieLoadingIndicator
import com.example.ui.components.WesalLottieSuccessBadge
import com.example.ui.components.WesalPanel
import com.example.ui.components.WesalSecondaryButton
import com.example.ui.components.WesalStatusBanner
import com.example.ui.components.WesalTextField
import com.example.ui.theme.WesalDimens
import com.example.ui.theme.WesalThemeTokens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun UsernameSetupScreen(
    initialDisplayName: String,
    initialAbout: String,
    initialUsername: String = "",
    onCheckAvailability: suspend (String) -> UsernameAvailability,
    onReserveProfile: suspend (username: String, displayName: String, about: String) -> Result<String>,
    onSignOut: () -> Unit,
    onCompleted: () -> Unit = {},
) {
    val tokens = WesalThemeTokens.colors
    val scope = rememberCoroutineScope()

    var usernameInput by rememberSaveable { mutableStateOf(initialUsername) }
    var displayNameInput by rememberSaveable {
        mutableStateOf(initialDisplayName.ifBlank { "مستخدم وصال" })
    }
    var aboutInput by rememberSaveable {
        mutableStateOf(initialAbout.ifBlank { "متاح على وصال" })
    }
    var availability by remember { mutableStateOf<UsernameAvailability>(UsernameAvailability.Idle) }
    var recheckTrigger by remember { mutableIntStateOf(0) }
    var isSaving by remember { mutableStateOf(false) }
    var submitError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(usernameInput, recheckTrigger) {
        submitError = null
        val cleaned = UsernamePolicy.normalizeInput(usernameInput)
        if (cleaned.isEmpty()) {
            availability = UsernameAvailability.Idle
            return@LaunchedEffect
        }
        val localValidation = UsernamePolicy.validate(cleaned)
        if (localValidation is UsernameValidationResult.Invalid) {
            availability = UsernameAvailability.Invalid(localValidation.message)
            return@LaunchedEffect
        }
        availability = UsernameAvailability.Checking(cleaned)
        delay(320L)
        availability = onCheckAvailability(cleaned)
    }

    val isUsernameReady = availability is UsernameAvailability.Available ||
        availability is UsernameAvailability.OwnCurrent
    val canSubmit = isUsernameReady && displayNameInput.trim().isNotEmpty() && !isSaving

    AuroraGlassBackground {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding(),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 500.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = tokens.accentSoft,
                        modifier = Modifier.size(56.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.AlternateEmail,
                                contentDescription = null,
                                tint = tokens.accentInk,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }
                    Text(
                        text = "اختر اسم المستخدم",
                        style = MaterialTheme.typography.headlineSmall,
                        color = tokens.inkPrimary,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = "يُستخدم @username للتواصل والبحث عنك دون مشاركة بريدك.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.inkSecondary,
                        textAlign = TextAlign.Center,
                    )
                }

                WesalPanel(
                    shape = RoundedCornerShape(WesalDimens.RadiusXl),
                    containerColor = tokens.surfaceGrouped,
                    elevation = WesalDimens.ElevationLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        // Live Profile Identity Preview
                        Surface(
                            color = tokens.surfaceInput,
                            shape = RoundedCornerShape(WesalDimens.RadiusLg),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                val previewName = displayNameInput.trim().ifBlank { "مستخدم وصال" }
                                val previewHandle = UsernamePolicy.normalizeInput(usernameInput).ifBlank { "username" }
                                WesalAvatar(
                                    name = previewName,
                                    size = 50.dp,
                                    online = isUsernameReady,
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = previewName,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = tokens.inkPrimary,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = "@$previewHandle",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = tokens.accentInk,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    if (aboutInput.isNotBlank()) {
                                        Text(
                                            text = aboutInput.trim(),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = tokens.inkSecondary,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            WesalTextField(
                                value = usernameInput,
                                onValueChange = { raw ->
                                    usernameInput = raw
                                        .removePrefix("@")
                                        .replace(" ", "")
                                        .take(UsernamePolicy.MAX_LENGTH)
                                },
                                label = "اسم المستخدم الفريد",
                                placeholder = "ahmed_iraq",
                                prefix = {
                                    Text(
                                        text = "@",
                                        fontWeight = FontWeight.Bold,
                                        color = tokens.accentInk,
                                    )
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Ascii,
                                    imeAction = ImeAction.Next,
                                ),
                                isError = availability is UsernameAvailability.Invalid ||
                                    availability is UsernameAvailability.Taken ||
                                    availability is UsernameAvailability.Error,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("username_setup_input"),
                            )
                        }

                        UsernameAvailabilityFeedback(
                            availability = availability,
                            onRetry = { recheckTrigger++ },
                        )

                        Text(
                            text = "3–30 خانة: أحرف إنجليزية وأرقام و _ فقط.",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.inkMuted,
                        )

                        WesalTextField(
                            value = displayNameInput,
                            onValueChange = { displayNameInput = it.take(60) },
                            label = "الاسم الظاهر في المحادثات",
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("username_setup_name_input"),
                        )

                        WesalTextField(
                            value = aboutInput,
                            onValueChange = { aboutInput = it.take(140) },
                            label = "النبذة التعريفية (اختياري)",
                            singleLine = false,
                            maxLines = 2,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("username_setup_bio_input"),
                        )

                        WesalStatusBanner(
                            visible = !submitError.isNullOrBlank(),
                            message = submitError.orEmpty(),
                            tone = WesalBannerTone.ERROR,
                        )

                        Button(
                            onClick = {
                                if (!canSubmit) return@Button
                                scope.launch {
                                    isSaving = true
                                    submitError = null
                                    onReserveProfile(
                                        usernameInput,
                                        displayNameInput,
                                        aboutInput.ifBlank { "متاح على وصال" },
                                    ).onSuccess {
                                        onCompleted()
                                    }.onFailure { err ->
                                        submitError = err.localizedMessage ?: "تعذر حجز اسم المستخدم"
                                        recheckTrigger++
                                    }
                                    isSaving = false
                                }
                            },
                            enabled = canSubmit,
                            shape = RoundedCornerShape(WesalDimens.RadiusMd),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = tokens.accentSolid,
                                contentColor = tokens.onAccentSolid,
                                disabledContainerColor = tokens.surfaceOverlay,
                                disabledContentColor = tokens.inkDisabled,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = WesalDimens.ButtonHeightLg)
                                .testTag("username_setup_submit_button"),
                        ) {
                            if (isSaving) {
                                WesalLottieLoadingIndicator(
                                    size = 26.dp,
                                    primaryColor = tokens.onAccentSolid,
                                    secondaryColor = tokens.onAccentSolid.copy(alpha = 0.72f),
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text("جارٍ الحفظ…")
                            } else {
                                Icon(Icons.Rounded.VerifiedUser, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "تثبيت اسم المستخدم والمتابعة",
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }

                WesalSecondaryButton(
                    text = "استخدام حساب Google آخر",
                    icon = Icons.AutoMirrored.Rounded.Logout,
                    onClick = onSignOut,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("username_setup_signout_button"),
                )
            }
        }
    }
}

@Composable
fun UsernameAvailabilityFeedback(
    availability: UsernameAvailability,
    onRetry: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val tokens = WesalThemeTokens.colors
    when (availability) {
        is UsernameAvailability.Idle -> Unit
        is UsernameAvailability.Checking -> {
            Row(
                modifier = modifier
                    .fillMaxWidth()
                    .testTag("username_availability_checking"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                WesalLottieLoadingIndicator(size = 22.dp)
                Text(
                    text = "جارٍ التحقق من توفر @${availability.username.lowercase()}…",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.inkSecondary,
                )
            }
        }
        is UsernameAvailability.Available -> {
            Row(
                modifier = modifier
                    .fillMaxWidth()
                    .testTag("username_availability_available"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                WesalLottieSuccessBadge(
                    size = 24.dp,
                    accentColor = tokens.statusSuccess,
                    triggerKey = availability.username,
                )
                Text(
                    text = "@${availability.username} متاح للتسجيل",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.statusSuccess,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        is UsernameAvailability.OwnCurrent -> {
            Row(
                modifier = modifier
                    .fillMaxWidth()
                    .testTag("username_availability_own"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                WesalLottieSuccessBadge(
                    size = 24.dp,
                    accentColor = tokens.accentInk,
                    triggerKey = availability.username,
                )
                Text(
                    text = "@${availability.username} هو معرّفك الحالي",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.accentInk,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        is UsernameAvailability.Taken -> {
            Row(
                modifier = modifier
                    .fillMaxWidth()
                    .testTag("username_availability_taken"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = tokens.statusError,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "@${availability.normalizedUsername} محجوز لمستخدم آخر",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.statusError,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        is UsernameAvailability.Invalid -> {
            Row(
                modifier = modifier
                    .fillMaxWidth()
                    .testTag("username_availability_invalid"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = tokens.statusError,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = availability.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.statusError,
                )
            }
        }
        is UsernameAvailability.Error -> {
            Row(
                modifier = modifier
                    .fillMaxWidth()
                    .testTag("username_availability_error"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = tokens.statusError,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = availability.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.statusError,
                    )
                }
                if (onRetry != null) {
                    TextButton(onClick = onRetry) {
                        Icon(
                            Icons.Rounded.Refresh,
                            contentDescription = null,
                            tint = tokens.accentInk,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("إعادة", color = tokens.accentInk)
                    }
                }
            }
        }
    }
}
