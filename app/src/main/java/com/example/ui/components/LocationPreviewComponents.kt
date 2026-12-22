package com.example.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.ui.theme.WesalDimens
import com.example.ui.theme.WesalThemeTokens
import java.util.Locale
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.tan

data class PendingLocationDraft(
    val lat: Double,
    val lng: Double,
    val label: String,
    val accuracyMeters: Float? = null,
)

data class OsmTileInfo(
    val tileUrl: String,
    val pinXFraction: Float,
    val pinYFraction: Float,
)

fun computeOsmTileInfo(lat: Double, lng: Double, zoom: Int = 15): OsmTileInfo {
    val clampedLat = lat.coerceIn(-85.0511, 85.0511)
    val clampedLng = lng.coerceIn(-180.0, 180.0)
    val z = zoom.coerceIn(1, 18)
    val n = 1 shl z
    val xExact = (clampedLng + 180.0) / 360.0 * n
    val xTile = floor(xExact).toInt().coerceIn(0, n - 1)
    val latRad = Math.toRadians(clampedLat)
    val yExact = (1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / Math.PI) / 2.0 * n
    val yTile = floor(yExact).toInt().coerceIn(0, n - 1)
    val fx = (xExact - xTile).toFloat().coerceIn(0.16f, 0.84f)
    val fy = (yExact - yTile).toFloat().coerceIn(0.16f, 0.84f)
    return OsmTileInfo(
        tileUrl = "https://tile.openstreetmap.org/$z/$xTile/$yTile.png",
        pinXFraction = fx,
        pinYFraction = fy,
    )
}

fun buildOsmStaticTileUrl(lat: Double, lng: Double, zoom: Int = 15): String =
    computeOsmTileInfo(lat, lng, zoom).tileUrl

fun buildOsmWebMapUrl(lat: Double, lng: Double, zoom: Int = 16): String =
    String.format(Locale.US, "https://www.openstreetmap.org/?mlat=%.6f&mlon=%.6f#map=%d/%.6f/%.6f", lat, lng, zoom, lat, lng)

@Composable
fun LocationMapPreviewBox(
    lat: Double,
    lng: Double,
    label: String,
    height: Dp = 140.dp,
    zoom: Int = 15,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val tokens = WesalThemeTokens.colors
    val tileInfo = remember(lat, lng, zoom) { computeOsmTileInfo(lat, lng, zoom) }
    val primaryColor = tokens.accentSolid
    val mapBase = tokens.canvasBase
    val mapMid = tokens.surfaceElevated
    val roadMinor = tokens.rimHighlight
    var tileLoaded by remember(tileInfo.tileUrl) { mutableStateOf(false) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(WesalDimens.RadiusMd))
            .background(mapBase)
            .border(WesalDimens.HairlineWidth, tokens.borderHairline, RoundedCornerShape(WesalDimens.RadiusMd)),
    ) {
        val boxW = maxWidth
        val boxH = maxHeight

        // Topological grid backdrop visible offline or while OSM tile loads
        val gridAlpha = if (tokens.isDark) 0.06f else 0.16f
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val bgBrush = Brush.linearGradient(colors = listOf(mapBase, mapMid, mapBase))
                    val stepX = size.width / 8f
                    val stepY = size.height / 5f
                    val gridColor = Color.White.copy(alpha = gridAlpha)
                    val majorRoadColor = primaryColor.copy(alpha = 0.28f)
                    onDrawBehind {
                        drawRect(brush = bgBrush)
                        for (i in 1..7) {
                            drawLine(gridColor, Offset(stepX * i, 0f), Offset(stepX * i, size.height), strokeWidth = 1.2f)
                        }
                        for (j in 1..4) {
                            drawLine(gridColor, Offset(0f, stepY * j), Offset(size.width, stepY * j), strokeWidth = 1.2f)
                        }
                        drawLine(
                            color = majorRoadColor,
                            start = Offset(0f, size.height * 0.78f),
                            end = Offset(size.width, size.height * 0.22f),
                            strokeWidth = 6f,
                        )
                        drawLine(
                            color = roadMinor,
                            start = Offset(size.width * 0.22f, 0f),
                            end = Offset(size.width * 0.68f, size.height),
                            strokeWidth = 4f,
                        )
                    }
                },
        )

        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Box(modifier = Modifier.fillMaxSize()) {
                SubcomposeAsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(tileInfo.tileUrl)
                        .addHeader("User-Agent", "WesalMessagingApp/1.0")
                        .crossfade(true)
                        .build(),
                    contentDescription = "معاينة الخريطة للموقع $label",
                    contentScale = ContentScale.FillBounds,
                    onSuccess = { tileLoaded = true },
                    onError = { tileLoaded = false },
                    modifier = Modifier.fillMaxSize(),
                    error = { /* Grid backdrop already rendered cleanly underneath */ },
                )

                val pinX = if (tileLoaded) boxW * tileInfo.pinXFraction else boxW * 0.5f
                val pinY = if (tileLoaded) boxH * tileInfo.pinYFraction else boxH * 0.5f

                Box(
                    modifier = Modifier
                        .offset(x = pinX - 20.dp, y = pinY - 34.dp)
                        .size(40.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(primaryColor.copy(alpha = 0.28f))
                    )
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(primaryColor)
                            .border(2.dp, tokens.onAccentSolid, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LocationOn,
                            contentDescription = null,
                            tint = tokens.onAccentSolid,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(WesalDimens.RadiusSm),
            color = tokens.mediaScrim.copy(alpha = 0.72f),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(8.dp),
        ) {
            Text(
                text = String.format(Locale.US, "%.5f, %.5f", lat, lng),
                style = MaterialTheme.typography.labelSmall,
                color = tokens.onAccentSolid,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
    }
}

@Composable
fun LocationSharePreviewDialog(
    draft: PendingLocationDraft,
    isRefreshing: Boolean,
    onRefreshLocation: () -> Unit,
    onConfirmSend: (lat: Double, lng: Double, finalLabel: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val tokens = WesalThemeTokens.colors
    var editableLabel by remember(draft.lat, draft.lng, draft.label) {
        mutableStateOf(draft.label)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.surfaceElevated,
        shape = RoundedCornerShape(WesalDimens.RadiusXl),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Rounded.MyLocation, contentDescription = null, tint = tokens.accentInk)
                Text(
                    text = "معاينة الموقع قبل الإرسال",
                    style = MaterialTheme.typography.titleLarge,
                    color = tokens.inkPrimary,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                LocationMapPreviewBox(
                    lat = draft.lat,
                    lng = draft.lng,
                    label = editableLabel,
                    height = 170.dp,
                    modifier = Modifier.testTag("location_share_map_preview"),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    draft.accuracyMeters?.takeIf { it > 0f }?.let { acc ->
                        WesalBadgePill(
                            text = "دقة تحديد الموقع: ±${acc.roundToInt()} م",
                        )
                    } ?: Spacer(Modifier.width(1.dp))

                    TextButton(
                        onClick = onRefreshLocation,
                        enabled = !isRefreshing,
                        modifier = Modifier.testTag("refresh_location_preview_button"),
                    ) {
                        if (isRefreshing) {
                            CircularProgressIndicator(
                                color = tokens.accentInk,
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(6.dp))
                        } else {
                            Icon(
                                Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = tokens.accentInk,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                        }
                        Text("تحديث", color = tokens.accentInk)
                    }
                }

                WesalTextField(
                    value = editableLabel,
                    onValueChange = { editableLabel = it.take(140) },
                    label = "وصف المكان (اختياري)",
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("location_label_input"),
                )
            }
        },
        confirmButton = {
            WesalPrimaryButton(
                text = "إرسال الموقع",
                icon = Icons.AutoMirrored.Rounded.Send,
                onClick = {
                    val cleanLabel = editableLabel.trim().ifBlank {
                        String.format(Locale.US, "%.5f, %.5f", draft.lat, draft.lng)
                    }
                    onConfirmSend(draft.lat, draft.lng, cleanLabel)
                },
                modifier = Modifier.testTag("confirm_share_location_button"),
            )
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("cancel_share_location_button"),
            ) {
                Text("إلغاء", color = tokens.inkSecondary)
            }
        },
    )
}

@Composable
fun LocationDetailPreviewDialog(
    lat: Double,
    lng: Double,
    label: String,
    onShowMessage: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val tokens = WesalThemeTokens.colors
    val coordsText = remember(lat, lng) { String.format(Locale.US, "%.6f, %.6f", lat, lng) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.surfaceElevated,
        shape = RoundedCornerShape(WesalDimens.RadiusXl),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.LocationOn, contentDescription = null, tint = tokens.accentInk)
                    Text(
                        text = label.ifBlank { "الموقع المشارَك" },
                        style = MaterialTheme.typography.titleLarge,
                        color = tokens.inkPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(WesalDimens.TouchMin)
                        .testTag("close_location_detail_button"),
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "إغلاق", tint = tokens.inkSecondary)
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                LocationMapPreviewBox(
                    lat = lat,
                    lng = lng,
                    label = label,
                    height = 210.dp,
                    zoom = 16,
                    modifier = Modifier.testTag("location_detail_map_preview"),
                )

                WesalPanel(
                    shape = RoundedCornerShape(WesalDimens.RadiusMd),
                    containerColor = tokens.surfaceInput,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "الإحداثيات",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.inkMuted,
                            )
                            Text(
                                text = coordsText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = tokens.inkPrimary,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        IconButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(coordsText))
                                onShowMessage("تم نسخ الإحداثيات")
                            },
                            modifier = Modifier
                                .size(WesalDimens.TouchMin)
                                .testTag("copy_location_coords_button"),
                        ) {
                            Icon(
                                Icons.Rounded.ContentCopy,
                                contentDescription = "نسخ الإحداثيات",
                                tint = tokens.accentInk,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            WesalPrimaryButton(
                text = "فتح في الخرائط",
                icon = Icons.AutoMirrored.Rounded.OpenInNew,
                onClick = {
                    val geoUri = Uri.parse("geo:$lat,$lng?q=$lat,$lng(${Uri.encode(label)})")
                    val opened = runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, geoUri))
                        true
                    }.getOrDefault(false)
                    if (!opened) {
                        val webUri = Uri.parse(buildOsmWebMapUrl(lat, lng))
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, webUri))
                        }.onFailure {
                            onShowMessage("تعذر فتح تطبيق الخرائط على هذا الجهاز")
                        }
                    }
                },
                modifier = Modifier.testTag("open_external_maps_button"),
            )
        },
        dismissButton = {
            WesalSecondaryButton(
                text = "إغلاق",
                onClick = onDismiss,
            )
        },
    )
}

