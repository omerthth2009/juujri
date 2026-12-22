package com.example.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Custom modern rounded vector icon set for Wesal's Frost Glass visual identity.
 * Replaces generic Material WhatsApp-style icons with cohesive fluid geometry.
 */
object WesalModernIcons {

    val ChatsFilled: ImageVector by lazy {
        vectorIcon("WesalChatsFilled") {
            path(fill = SolidColor(Color.Black), pathFillType = PathFillType.EvenOdd) {
                moveTo(12f, 3f)
                curveTo(6.48f, 3f, 2f, 6.92f, 2f, 11.75f)
                curveTo(2f, 14.32f, 3.26f, 16.63f, 5.27f, 18.23f)
                lineTo(4.45f, 21.18f)
                curveTo(4.28f, 21.79f, 4.91f, 22.29f, 5.48f, 22.01f)
                lineTo(8.98f, 20.28f)
                curveTo(9.94f, 20.43f, 10.95f, 20.5f, 12f, 20.5f)
                curveTo(17.52f, 20.5f, 22f, 16.58f, 22f, 11.75f)
                curveTo(22f, 6.92f, 17.52f, 3f, 12f, 3f)
                close()
                // Clean inner speech pill cutout
                moveTo(8f, 10.6f)
                arcTo(1.15f, 1.15f, 0f, true, false, 8f, 12.9f)
                arcTo(1.15f, 1.15f, 0f, true, false, 8f, 10.6f)
                close()
                moveTo(12f, 10.6f)
                arcTo(1.15f, 1.15f, 0f, true, false, 12f, 12.9f)
                arcTo(1.15f, 1.15f, 0f, true, false, 12f, 10.6f)
                close()
                moveTo(16f, 10.6f)
                arcTo(1.15f, 1.15f, 0f, true, false, 16f, 12.9f)
                arcTo(1.15f, 1.15f, 0f, true, false, 16f, 10.6f)
                close()
            }
        }
    }

    val ChatsOutline: ImageVector by lazy {
        vectorIcon("WesalChatsOutline") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12f, 3.5f)
                curveTo(6.75f, 3.5f, 2.5f, 7.2f, 2.5f, 11.75f)
                curveTo(2.5f, 14.2f, 3.72f, 16.4f, 5.66f, 17.92f)
                lineTo(4.92f, 20.68f)
                curveTo(4.78f, 21.18f, 5.29f, 21.58f, 5.75f, 21.34f)
                lineTo(8.98f, 19.68f)
                curveTo(9.94f, 19.89f, 10.95f, 20f, 12f, 20f)
                curveTo(17.25f, 20f, 21.5f, 16.3f, 21.5f, 11.75f)
                curveTo(21.5f, 7.2f, 17.25f, 3.5f, 12f, 3.5f)
                close()
                moveTo(8.5f, 11.75f)
                lineTo(8.55f, 11.75f)
                moveTo(12f, 11.75f)
                lineTo(12.05f, 11.75f)
                moveTo(15.5f, 11.75f)
                lineTo(15.55f, 11.75f)
            }
        }
    }

    val StoriesFilled: ImageVector by lazy {
        vectorIcon("WesalStoriesFilled") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round,
            ) {
                moveTo(12f, 2.75f)
                arcTo(9.25f, 9.25f, 0f, false, true, 20.9f, 9.5f)
                moveTo(20.9f, 14.5f)
                arcTo(9.25f, 9.25f, 0f, false, true, 12f, 21.25f)
                moveTo(8.2f, 20.4f)
                arcTo(9.25f, 9.25f, 0f, false, true, 3.1f, 14.5f)
                moveTo(3.1f, 9.5f)
                arcTo(9.25f, 9.25f, 0f, false, true, 8.2f, 3.6f)
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 7.2f)
                lineTo(13.35f, 10.65f)
                lineTo(16.8f, 12f)
                lineTo(13.35f, 13.35f)
                lineTo(12f, 16.8f)
                lineTo(10.65f, 13.35f)
                lineTo(7.2f, 12f)
                lineTo(10.65f, 10.65f)
                close()
            }
        }
    }

    val StoriesOutline: ImageVector by lazy {
        vectorIcon("WesalStoriesOutline") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
            ) {
                moveTo(12f, 3f)
                arcTo(9f, 9f, 0f, false, true, 20.6f, 9.3f)
                moveTo(20.6f, 14.7f)
                arcTo(9f, 9f, 0f, false, true, 12f, 21f)
                moveTo(8.3f, 20.2f)
                arcTo(9f, 9f, 0f, false, true, 3.4f, 14.7f)
                moveTo(3.4f, 9.3f)
                arcTo(9f, 9f, 0f, false, true, 8.3f, 3.8f)
            }
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12f, 8f)
                lineTo(13.1f, 10.9f)
                lineTo(16f, 12f)
                lineTo(13.1f, 13.1f)
                lineTo(12f, 16f)
                lineTo(10.9f, 13.1f)
                lineTo(8f, 12f)
                lineTo(10.9f, 10.9f)
                close()
            }
        }
    }

    val CallsFilled: ImageVector by lazy {
        vectorIcon("WesalCallsFilled") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(6.62f, 3.2f)
                curveTo(7.45f, 2.74f, 8.48f, 3.05f, 8.95f, 3.88f)
                lineTo(10.35f, 6.38f)
                curveTo(10.75f, 7.1f, 10.56f, 8.01f, 9.9f, 8.51f)
                lineTo(8.72f, 9.4f)
                curveTo(9.72f, 11.45f, 11.55f, 13.28f, 13.6f, 14.28f)
                lineTo(14.49f, 13.1f)
                curveTo(14.99f, 12.44f, 15.9f, 12.25f, 16.62f, 12.65f)
                lineTo(19.12f, 14.05f)
                curveTo(19.95f, 14.52f, 20.26f, 15.55f, 19.8f, 16.38f)
                lineTo(18.92f, 17.98f)
                curveTo(18.18f, 19.32f, 16.65f, 20.02f, 15.14f, 19.72f)
                curveTo(9.62f, 18.62f, 5.38f, 14.38f, 4.28f, 8.86f)
                curveTo(3.98f, 7.35f, 4.68f, 5.82f, 6.02f, 5.08f)
                close()
            }
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
            ) {
                moveTo(14.5f, 5.5f)
                arcTo(4f, 4f, 0f, false, true, 18.5f, 9.5f)
                moveTo(14.5f, 2.5f)
                arcTo(7f, 7f, 0f, false, true, 21.5f, 9.5f)
            }
        }
    }

    val CallsOutline: ImageVector by lazy {
        vectorIcon("WesalCallsOutline") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(6.62f, 3.6f)
                curveTo(7.35f, 3.2f, 8.26f, 3.47f, 8.68f, 4.2f)
                lineTo(9.95f, 6.45f)
                curveTo(10.3f, 7.08f, 10.14f, 7.88f, 9.56f, 8.32f)
                lineTo(8.52f, 9.12f)
                curveTo(9.58f, 11.25f, 11.75f, 13.42f, 13.88f, 14.48f)
                lineTo(14.68f, 13.44f)
                curveTo(15.12f, 12.86f, 15.92f, 12.7f, 16.55f, 13.05f)
                lineTo(18.8f, 14.32f)
                curveTo(19.53f, 14.74f, 19.8f, 15.65f, 19.4f, 16.38f)
                lineTo(18.62f, 17.78f)
                curveTo(17.95f, 18.98f, 16.58f, 19.62f, 15.22f, 19.34f)
                curveTo(9.95f, 18.28f, 5.72f, 14.05f, 4.66f, 8.78f)
                curveTo(4.38f, 7.42f, 5.02f, 6.05f, 6.22f, 5.38f)
                close()
                moveTo(14.8f, 5.6f)
                arcTo(3.6f, 3.6f, 0f, false, true, 18.4f, 9.2f)
            }
        }
    }

    val CommunitiesFilled: ImageVector by lazy {
        vectorIcon("WesalCommunitiesFilled") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(9f, 5.5f)
                arcTo(3.2f, 3.2f, 0f, true, false, 9f, 11.9f)
                arcTo(3.2f, 3.2f, 0f, true, false, 9f, 5.5f)
                close()
                moveTo(16.5f, 7f)
                arcTo(2.4f, 2.4f, 0f, true, false, 16.5f, 11.8f)
                arcTo(2.4f, 2.4f, 0f, true, false, 16.5f, 7f)
                close()
                moveTo(3.5f, 18.5f)
                curveTo(3.5f, 15.46f, 5.96f, 13.4f, 9f, 13.4f)
                curveTo(12.04f, 13.4f, 14.5f, 15.46f, 14.5f, 18.5f)
                curveTo(14.5f, 19.05f, 14.05f, 19.5f, 13.5f, 19.5f)
                lineTo(4.5f, 19.5f)
                curveTo(3.95f, 19.5f, 3.5f, 19.05f, 3.5f, 18.5f)
                close()
                moveTo(15.6f, 13.7f)
                curveTo(18.1f, 13.85f, 20.5f, 15.55f, 20.5f, 18.3f)
                curveTo(20.5f, 18.96f, 19.96f, 19.5f, 19.3f, 19.5f)
                lineTo(15.8f, 19.5f)
                curveTo(16.25f, 18.7f, 16.3f, 16.2f, 15.6f, 13.7f)
                close()
            }
        }
    }

    val CommunitiesOutline: ImageVector by lazy {
        vectorIcon("WesalCommunitiesOutline") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(9.2f, 5.8f)
                arcTo(3f, 3f, 0f, true, false, 9.2f, 11.8f)
                arcTo(3f, 3f, 0f, true, false, 9.2f, 5.8f)
                close()
                moveTo(3.5f, 19f)
                curveTo(3.5f, 16f, 6f, 14f, 9.2f, 14f)
                curveTo(12.4f, 14f, 14.9f, 16f, 14.9f, 19f)
                moveTo(16.2f, 7f)
                arcTo(2.3f, 2.3f, 0f, true, true, 16.2f, 11.6f)
                moveTo(16.4f, 14.2f)
                curveTo(18.6f, 14.5f, 20.5f, 16f, 20.5f, 18.8f)
            }
        }
    }

    val SettingsFilled: ImageVector by lazy {
        vectorIcon("WesalSettingsFilled") {
            path(fill = SolidColor(Color.Black), pathFillType = PathFillType.EvenOdd) {
                moveTo(10.35f, 2.8f)
                curveTo(10.65f, 2.25f, 11.35f, 2f, 12f, 2f)
                curveTo(12.65f, 2f, 13.35f, 2.25f, 13.65f, 2.8f)
                lineTo(14.3f, 4.05f)
                curveTo(14.52f, 4.48f, 15f, 4.7f, 15.48f, 4.58f)
                lineTo(16.85f, 4.24f)
                curveTo(17.46f, 4.09f, 18.12f, 4.35f, 18.45f, 4.9f)
                lineTo(19.65f, 6.95f)
                curveTo(19.98f, 7.5f, 19.92f, 8.2f, 19.5f, 8.68f)
                lineTo(18.56f, 9.75f)
                curveTo(18.24f, 10.12f, 18.24f, 10.66f, 18.56f, 11.03f)
                lineTo(19.5f, 12.1f)
                curveTo(19.92f, 12.58f, 19.98f, 13.28f, 19.65f, 13.83f)
                lineTo(18.45f, 15.88f)
                curveTo(18.12f, 16.43f, 17.46f, 16.69f, 16.85f, 16.54f)
                lineTo(15.48f, 16.2f)
                curveTo(15f, 16.08f, 14.52f, 16.3f, 14.3f, 16.73f)
                lineTo(13.65f, 17.98f)
                curveTo(13.35f, 18.53f, 12.65f, 18.78f, 12f, 18.78f)
                curveTo(11.35f, 18.78f, 10.65f, 18.53f, 10.35f, 17.98f)
                lineTo(9.7f, 16.73f)
                curveTo(9.48f, 16.3f, 9f, 16.08f, 8.52f, 16.2f)
                lineTo(7.15f, 16.54f)
                curveTo(6.54f, 16.69f, 5.88f, 16.43f, 5.55f, 15.88f)
                lineTo(4.35f, 13.83f)
                curveTo(4.02f, 13.28f, 4.08f, 12.58f, 4.5f, 12.1f)
                lineTo(5.44f, 11.03f)
                curveTo(5.76f, 10.66f, 5.76f, 10.12f, 5.44f, 9.75f)
                lineTo(4.5f, 8.68f)
                curveTo(4.08f, 8.2f, 4.02f, 7.5f, 4.35f, 6.95f)
                lineTo(5.55f, 4.9f)
                curveTo(5.88f, 4.35f, 6.54f, 4.09f, 7.15f, 4.24f)
                lineTo(8.52f, 4.58f)
                curveTo(9f, 4.7f, 9.48f, 4.48f, 9.7f, 4.05f)
                close()
                moveTo(12f, 7.4f)
                arcTo(3f, 3f, 0f, true, false, 12f, 13.4f)
                arcTo(3f, 3f, 0f, true, false, 12f, 7.4f)
                close()
            }
        }
    }

    val SettingsOutline: ImageVector by lazy {
        vectorIcon("WesalSettingsOutline") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12f, 8.8f)
                arcTo(3.2f, 3.2f, 0f, true, false, 12f, 15.2f)
                arcTo(3.2f, 3.2f, 0f, true, false, 12f, 8.8f)
                close()
                moveTo(19.4f, 15f)
                arcTo(1.65f, 1.65f, 0f, false, false, 19.73f, 16.82f)
                lineTo(19.79f, 16.88f)
                arcTo(2f, 2f, 0f, false, true, 16.96f, 19.71f)
                lineTo(16.9f, 19.65f)
                arcTo(1.65f, 1.65f, 0f, false, false, 15.08f, 19.32f)
                arcTo(1.65f, 1.65f, 0f, false, false, 14.08f, 20.83f)
                verticalLineTo(21f)
                arcTo(2f, 2f, 0f, false, true, 10.08f, 21f)
                verticalLineTo(20.91f)
                arcTo(1.65f, 1.65f, 0f, false, false, 9f, 19.4f)
                arcTo(1.65f, 1.65f, 0f, false, false, 7.18f, 19.73f)
                lineTo(7.12f, 19.79f)
                arcTo(2f, 2f, 0f, false, true, 4.29f, 16.96f)
                lineTo(4.35f, 16.9f)
                arcTo(1.65f, 1.65f, 0f, false, false, 4.68f, 15.08f)
                arcTo(1.65f, 1.65f, 0f, false, false, 3.17f, 14.08f)
                horizontalLineTo(3f)
                arcTo(2f, 2f, 0f, false, true, 3f, 10.08f)
                horizontalLineTo(3.09f)
                arcTo(1.65f, 1.65f, 0f, false, false, 4.6f, 9f)
                arcTo(1.65f, 1.65f, 0f, false, false, 4.27f, 7.18f)
                lineTo(4.21f, 7.12f)
                arcTo(2f, 2f, 0f, false, true, 7.04f, 4.29f)
                lineTo(7.1f, 4.35f)
                arcTo(1.65f, 1.65f, 0f, false, false, 8.92f, 4.68f)
                horizontalLineTo(9f)
                arcTo(1.65f, 1.65f, 0f, false, false, 10f, 3.17f)
                verticalLineTo(3f)
                arcTo(2f, 2f, 0f, false, true, 14f, 3f)
                verticalLineTo(3.09f)
                arcTo(1.65f, 1.65f, 0f, false, false, 15f, 4.6f)
                arcTo(1.65f, 1.65f, 0f, false, false, 16.82f, 4.27f)
                lineTo(16.88f, 4.21f)
                arcTo(2f, 2f, 0f, false, true, 19.71f, 7.04f)
                lineTo(19.65f, 7.1f)
                arcTo(1.65f, 1.65f, 0f, false, false, 19.32f, 8.92f)
                verticalLineTo(9f)
                arcTo(1.65f, 1.65f, 0f, false, false, 20.83f, 10f)
                horizontalLineTo(21f)
                arcTo(2f, 2f, 0f, false, true, 21f, 14f)
                horizontalLineTo(20.91f)
                arcTo(1.65f, 1.65f, 0f, false, false, 19.4f, 15f)
                close()
            }
        }
    }

    val NewCompose: ImageVector by lazy {
        vectorIcon("WesalNewCompose") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12f, 4f)
                horizontalLineTo(6.5f)
                curveTo(4.84f, 4f, 3.5f, 5.34f, 3.5f, 7f)
                verticalLineTo(17.5f)
                curveTo(3.5f, 19.16f, 4.84f, 20.5f, 6.5f, 20.5f)
                horizontalLineTo(17f)
                curveTo(18.66f, 20.5f, 20f, 19.16f, 20f, 17.5f)
                verticalLineTo(12f)
                moveTo(17.5f, 3.5f)
                lineTo(20.5f, 6.5f)
                lineTo(11.5f, 15.5f)
                horizontalLineTo(8.5f)
                verticalLineTo(12.5f)
                close()
            }
        }
    }

    val BiometricLock: ImageVector by lazy {
        vectorIcon("WesalBiometricLock") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(7f, 10.5f)
                verticalLineTo(7.8f)
                curveTo(7f, 5.15f, 9.24f, 3f, 12f, 3f)
                curveTo(14.76f, 3f, 17f, 5.15f, 17f, 7.8f)
                verticalLineTo(10.5f)
                moveTo(5.5f, 10.5f)
                horizontalLineTo(18.5f)
                curveTo(19.6f, 10.5f, 20.5f, 11.4f, 20.5f, 12.5f)
                verticalLineTo(18.5f)
                curveTo(20.5f, 19.6f, 19.6f, 20.5f, 18.5f, 20.5f)
                horizontalLineTo(5.5f)
                curveTo(4.4f, 20.5f, 3.5f, 19.6f, 3.5f, 18.5f)
                verticalLineTo(12.5f)
                curveTo(3.5f, 11.4f, 4.4f, 10.5f, 5.5f, 10.5f)
                close()
                moveTo(12f, 14.5f)
                verticalLineTo(16.8f)
            }
        }
    }

    val DisappearingTimer: ImageVector by lazy {
        vectorIcon("WesalDisappearingTimer") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(10f, 2.5f)
                horizontalLineTo(14f)
                moveTo(12f, 13.5f)
                lineTo(15f, 10.5f)
                moveTo(19.8f, 13f)
                arcTo(7.8f, 7.8f, 0f, true, true, 12f, 5.2f)
                arcTo(7.8f, 7.8f, 0f, false, true, 17.5f, 7.5f)
            }
        }
    }

    val MoonNight: ImageVector by lazy {
        vectorIcon("WesalMoonNight") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(20.2f, 14.6f)
                arcTo(8.3f, 8.3f, 0f, true, true, 9.4f, 3.8f)
                arcTo(6.6f, 6.6f, 0f, false, false, 20.2f, 14.6f)
                close()
            }
        }
    }

    val SunLight: ImageVector by lazy {
        vectorIcon("WesalSunLight") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12f, 7.5f)
                arcTo(4.5f, 4.5f, 0f, true, false, 12f, 16.5f)
                arcTo(4.5f, 4.5f, 0f, true, false, 12f, 7.5f)
                close()
                moveTo(12f, 2.5f)
                verticalLineTo(4.3f)
                moveTo(12f, 19.7f)
                verticalLineTo(21.5f)
                moveTo(4.3f, 12f)
                horizontalLineTo(2.5f)
                moveTo(21.5f, 12f)
                horizontalLineTo(19.7f)
                moveTo(5.3f, 5.3f)
                lineTo(6.6f, 6.6f)
                moveTo(17.4f, 17.4f)
                lineTo(18.7f, 18.7f)
                moveTo(18.7f, 5.3f)
                lineTo(17.4f, 6.6f)
                moveTo(6.6f, 17.4f)
                lineTo(5.3f, 18.7f)
            }
        }
    }

    val AutoThemeMode: ImageVector by lazy {
        vectorIcon("WesalAutoThemeMode") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12f, 3f)
                arcTo(9f, 9f, 0f, true, false, 12f, 21f)
                arcTo(9f, 9f, 0f, true, false, 12f, 3f)
                close()
                moveTo(12f, 3f)
                verticalLineTo(21f)
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 5.5f)
                arcTo(6.5f, 6.5f, 0f, false, true, 12f, 18.5f)
                close()
            }
        }
    }

    private inline fun vectorIcon(
        name: String,
        block: ImageVector.Builder.() -> Unit,
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply(block).build()
}
