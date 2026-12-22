package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.util.Size
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.model.PrivateUser
import com.example.data.model.UsernamePolicy
import com.example.data.model.UsernameValidationResult
import com.example.ui.components.AuroraGlassBackground
import com.example.ui.components.FrostedGlassSurface
import com.example.ui.components.GlassGradientButton
import com.example.ui.components.WesalAvatar
import com.example.ui.components.WesalSubScreenTopBar
import com.example.ui.components.wesalInteractiveTilt
import com.example.ui.theme.LocalWesalColors
import com.example.ui.theme.WesalDimens
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

object QrCodeUtils {
    fun wesalUriFor(username: String): String {
        val norm = UsernamePolicy.normalizeKey(username)
        return "wesal://u/$norm"
    }

    fun extractUsernameFromQr(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val candidate = when {
            trimmed.startsWith("wesal://u/", ignoreCase = true) ->
                trimmed.substringAfter("wesal://u/").substringBefore("?").substringBefore("/")
            trimmed.contains("wesal.app/u/", ignoreCase = true) ->
                trimmed.substringAfter("wesal.app/u/").substringBefore("?").substringBefore("/")
            else -> trimmed
        }
        val clean = UsernamePolicy.normalizeInput(candidate)
        return if (UsernamePolicy.validate(clean) is UsernameValidationResult.Valid) {
            UsernamePolicy.normalizeKey(clean)
        } else {
            null
        }
    }

    fun generateQrBitmap(
        content: String,
        sizePx: Int = 520,
        fgColor: Int = AndroidColor.rgb(15, 23, 42),
        bgColor: Int = AndroidColor.WHITE,
    ): Bitmap {
        val hints = mapOf(
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.MARGIN to 1,
        )
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(sizePx * sizePx)
        for (y in 0 until sizePx) {
            val offset = y * sizePx
            for (x in 0 until sizePx) {
                pixels[offset + x] = if (matrix[x, y]) fgColor else bgColor
            }
        }
        bmp.setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
        return bmp
    }

    internal fun calculateQrInSampleSize(
        rawWidth: Int,
        rawHeight: Int,
        maxDimensionPx: Int = 1280,
        maxPixels: Long = 3_500_000L,
    ): Int {
        if (rawWidth <= 0 || rawHeight <= 0 || maxDimensionPx <= 0) return 1
        var sample = 1
        while (
            maxOf(rawWidth / sample, rawHeight / sample) > maxDimensionPx * 2 ||
            (rawWidth.toLong() / sample) * (rawHeight.toLong() / sample) > maxPixels
        ) {
            sample *= 2
        }
        return sample.coerceAtLeast(1)
    }

    fun decodeQrFromUri(
        context: Context,
        uri: Uri,
        maxDimensionPx: Int = 1280,
        maxPixels: Long = 3_500_000L,
    ): String? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val readBounds = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
            true
        } ?: false
        if (!readBounds || bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = calculateQrInSampleSize(
                rawWidth = bounds.outWidth,
                rawHeight = bounds.outHeight,
                maxDimensionPx = maxDimensionPx,
                maxPixels = maxPixels,
            )
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return null
        return try {
            decodeQrFromBitmap(decoded)
        } finally {
            if (!decoded.isRecycled) {
                decoded.recycle()
            }
        }
    }

    fun decodeQrFromBitmap(bitmap: Bitmap): String? {
        val scaled = if (bitmap.width > 1000 || bitmap.height > 1000) {
            val ratio = minOf(1000f / bitmap.width, 1000f / bitmap.height)
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * ratio).toInt().coerceAtLeast(1),
                (bitmap.height * ratio).toInt().coerceAtLeast(1),
                true,
            )
        } else {
            bitmap
        }
        return try {
            val w = scaled.width
            val h = scaled.height
            val pixels = IntArray(w * h)
            scaled.getPixels(pixels, 0, w, 0, 0, w, h)
            val source = RGBLuminanceSource(w, h, pixels)
            val reader = MultiFormatReader().apply {
                setHints(
                    mapOf(
                        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                        DecodeHintType.TRY_HARDER to true,
                    )
                )
            }
            runCatching {
                reader.decode(BinaryBitmap(HybridBinarizer(source))).text
            }.getOrNull()
        } finally {
            if (scaled !== bitmap && !scaled.isRecycled) {
                scaled.recycle()
            }
        }
    }

    fun decodeQrFromYuvPlane(
        yData: ByteArray,
        width: Int,
        height: Int,
        rowStride: Int,
    ): String? {
        val packed = if (rowStride == width) {
            yData
        } else {
            ByteArray(width * height).also { out ->
                var srcPos = 0
                var dstPos = 0
                for (row in 0 until height) {
                    if (srcPos + width <= yData.size) {
                        System.arraycopy(yData, srcPos, out, dstPos, width)
                    }
                    srcPos += rowStride
                    dstPos += width
                }
            }
        }
        val source = PlanarYUVLuminanceSource(packed, width, height, 0, 0, width, height, false)
        val reader = MultiFormatReader().apply {
            setHints(mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE)))
        }
        return runCatching {
            reader.decode(BinaryBitmap(HybridBinarizer(source))).text
        }.getOrNull()
    }

    suspend fun shareQrCard(
        context: Context,
        qrBitmap: Bitmap,
        username: String,
        displayName: String,
        appName: String,
    ): Result<Unit> = runCatching {
        val uri = withContext(Dispatchers.IO) {
            val card = Bitmap.createBitmap(720, 880, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(card)
            canvas.drawColor(AndroidColor.rgb(247, 248, 250))
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)

            paint.color = AndroidColor.WHITE
            canvas.drawRoundRect(RectF(40f, 40f, 680f, 840f), 42f, 42f, paint)

            paint.color = AndroidColor.rgb(59, 91, 219)
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = 40f
            paint.isFakeBoldText = true
            canvas.drawText(displayName, 360f, 120f, paint)

            paint.textSize = 30f
            paint.isFakeBoldText = false
            paint.color = AndroidColor.rgb(71, 85, 105)
            canvas.drawText("@$username", 360f, 168f, paint)

            val scaledQr = Bitmap.createScaledBitmap(qrBitmap, 520, 520, false)
            canvas.drawBitmap(scaledQr, 100f, 210f, null)

            paint.textSize = 26f
            paint.color = AndroidColor.rgb(59, 91, 219)
            canvas.drawText("امسح الرمز للتواصل عبر $appName", 360f, 790f, paint)

            val dir = File(context.cacheDir, "shared_files").apply { mkdirs() }
            val file = File(dir, "wesal_qr_${UsernamePolicy.normalizeKey(username)}.png")
            FileOutputStream(file).use { out ->
                card.compress(Bitmap.CompressFormat.PNG, 95, out)
            }
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, "تواصل معي على $appName عبر @$username\n${wesalUriFor(username)}")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "مشاركة بطاقة QR").apply {
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        withContext(Dispatchers.Main) {
            context.startActivity(chooser)
        }
    }
}

@Composable
fun QrIdentityScreen(
    currentUser: PrivateUser?,
    onBack: () -> Unit,
    onOpenScanner: () -> Unit,
    onDecodedUsername: (String) -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val glass = LocalWesalColors.current
    val appName = stringResource(id = R.string.app_name)

    val username = currentUser?.username?.takeIf { it.isNotBlank() }.orEmpty()
    val displayName = currentUser?.displayName?.ifBlank { "مستخدم وصال" } ?: "مستخدم وصال"
    val qrUri = remember(username) { if (username.isNotBlank()) QrCodeUtils.wesalUriFor(username) else "" }
    val qrBitmap by produceState<Bitmap?>(initialValue = null, qrUri) {
        value = if (qrUri.isNotBlank()) {
            withContext(Dispatchers.Default) { QrCodeUtils.generateQrBitmap(qrUri, 540) }
        } else {
            null
        }
    }

    val photoQrPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val decoded = withContext(Dispatchers.IO) {
                    runCatching {
                        QrCodeUtils.decodeQrFromUri(context, uri)
                    }.getOrNull()
                }
                val parsed = decoded?.let { QrCodeUtils.extractUsernameFromQr(it) }
                if (parsed != null) {
                    onDecodedUsername(parsed)
                } else {
                    snackbarHostState.showSnackbar("لم يتم العثور على رمز وصال صالح في هذه الصورة")
                }
            }
        }
    }

    BackHandler(onBack = onBack)

    AuroraGlassBackground {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
            topBar = {
                WesalSubScreenTopBar(
                    title = "هوية QR السريعة",
                    onBack = onBack,
                )
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = innerPadding.calculateTopPadding())
                    .navigationBarsPadding(),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = WesalDimens.MaxContentWidth)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = WesalDimens.ScreenHorizontal, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    FrostedGlassSurface(
                        shape = RoundedCornerShape(WesalDimens.RadiusLg),
                        containerColor = glass.glassHigh,
                        elevation = 8.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .wesalInteractiveTilt(maxTiltDegrees = 5f, pressScale = 0.99f),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            WesalAvatar(
                                name = displayName,
                                size = WesalDimens.AvatarProfile,
                                photoBase64 = currentUser?.photoBase64,
                            )
                            Text(
                                text = displayName,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            if (username.isNotBlank()) {
                                Text(
                                    text = "@$username",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }

                            if (username.isNotBlank()) {
                                val readyQr = qrBitmap
                                if (readyQr != null) {
                                    Surface(
                                        shape = RoundedCornerShape(WesalDimens.RadiusLg),
                                        color = Color.White,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        shadowElevation = 6.dp,
                                        modifier = Modifier.padding(vertical = 4.dp),
                                    ) {
                                        Image(
                                            bitmap = readyQr.asImageBitmap(),
                                            contentDescription = "رمز QR الخاص بحسابك",
                                            modifier = Modifier
                                                .size(224.dp)
                                                .padding(14.dp),
                                        )
                                    }
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(224.dp)
                                            .padding(14.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        androidx.compose.material3.CircularProgressIndicator()
                                    }
                                }
                                Text(
                                    text = "دع أصدقاءك يمسحون الرمز لإضافتك وبدء المحادثة فوراً",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(qrUri))
                                            scope.launch { snackbarHostState.showSnackbar("تم نسخ رابط QR: $qrUri") }
                                        },
                                        shape = RoundedCornerShape(WesalDimens.RadiusMd),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(WesalDimens.TouchMin)
                                            .testTag("copy_qr_uri_button"),
                                    ) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("نسخ الرابط")
                                    }
                                    FilledTonalButton(
                                        enabled = readyQr != null,
                                        onClick = {
                                            val bmp = readyQr ?: return@FilledTonalButton
                                            scope.launch {
                                                QrCodeUtils.shareQrCard(context, bmp, username, displayName, appName)
                                                    .onFailure {
                                                        snackbarHostState.showSnackbar("تعذر فتح شاشة مشاركة بطاقة QR")
                                                    }
                                            }
                                        },
                                        shape = RoundedCornerShape(WesalDimens.RadiusMd),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(WesalDimens.TouchMin)
                                            .testTag("share_qr_card_button"),
                                    ) {
                                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("مشاركة البطاقة")
                                    }
                                }
                            } else {
                                Text(
                                    text = "يرجى إتمام إعداد @username لتوليد بطاقة QR الخاصة بك.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }

                    GlassGradientButton(
                        text = "مسح رمز QR لمستخدم آخر",
                        icon = Icons.Rounded.QrCodeScanner,
                        onClick = onOpenScanner,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("open_qr_scanner_button"),
                    )

                    OutlinedButton(
                        onClick = {
                            photoQrPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        shape = RoundedCornerShape(WesalDimens.RadiusMd),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(WesalDimens.TouchMin)
                            .testTag("pick_qr_photo_button"),
                    ) {
                        Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("قراءة رمز QR من صورة محفوظة")
                    }
                }
            }
        }
    }
}

@Composable
fun QrScannerScreen(
    onBack: () -> Unit,
    onScannedUsername: (String) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val glass = LocalWesalColors.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val photoQrPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val decoded = withContext(Dispatchers.IO) {
                    runCatching {
                        QrCodeUtils.decodeQrFromUri(context, uri)
                    }.getOrNull()
                }
                val parsed = decoded?.let { QrCodeUtils.extractUsernameFromQr(it) }
                if (parsed != null) {
                    onScannedUsername(parsed)
                } else {
                    snackbarHostState.showSnackbar("تعذر قراءة معرّف وصال من هذه الصورة")
                }
            }
        }
    }

    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    var torchOn by remember { mutableStateOf(false) }
    val handledOnce = remember { AtomicBoolean(false) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { analysisExecutor.shutdown() }
        }
    }

    BackHandler(onBack = onBack)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF090D16)),
    ) {
        if (hasCameraPermission) {
            AndroidView(
                factory = { ctx ->
                    val previewView = PreviewView(ctx)
                    val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                    cameraProviderFuture.addListener({
                        runCatching {
                            val provider = cameraProviderFuture.get()
                            val preview = Preview.Builder().build().also {
                                it.surfaceProvider = previewView.surfaceProvider
                            }
                            val analysis = ImageAnalysis.Builder()
                                .setTargetResolution(Size(960, 720))
                                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                .build()
                                .also { imageAnalysis ->
                                    imageAnalysis.setAnalyzer(analysisExecutor) { imageProxy ->
                                        try {
                                            val plane = imageProxy.planes.firstOrNull()
                                            if (plane != null && !handledOnce.get()) {
                                                val buffer = plane.buffer
                                                val bytes = ByteArray(buffer.remaining())
                                                buffer.get(bytes)
                                                val raw = QrCodeUtils.decodeQrFromYuvPlane(
                                                    yData = bytes,
                                                    width = imageProxy.width,
                                                    height = imageProxy.height,
                                                    rowStride = plane.rowStride,
                                                )
                                                val parsed = raw?.let { QrCodeUtils.extractUsernameFromQr(it) }
                                                if (parsed != null && handledOnce.compareAndSet(false, true)) {
                                                    scope.launch(Dispatchers.Main) {
                                                        onScannedUsername(parsed)
                                                    }
                                                }
                                            }
                                        } finally {
                                            imageProxy.close()
                                        }
                                    }
                                }
                            provider.unbindAll()
                            cameraRef = provider.bindToLifecycle(
                                lifecycleOwner,
                                CameraSelector.DEFAULT_BACK_CAMERA,
                                preview,
                                analysis,
                            )
                        }.onFailure {
                            scope.launch {
                                snackbarHostState.showSnackbar("تعذر تشغيل الكاميرا لمسح رمز QR؛ يمكنك اختيار صورة من المعرض")
                            }
                        }
                    }, ContextCompat.getMainExecutor(ctx))
                    previewView
                },
                modifier = Modifier.fillMaxSize(),
            )

            // Viewfinder reticle
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(250.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .border(
                        width = 2.5.dp,
                        color = MaterialTheme.colorScheme.primary,
                        shape = RoundedCornerShape(24.dp),
                    ),
            )
        } else {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.CameraAlt,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(44.dp),
                )
                Text(
                    text = "مطلوب إذن الكاميرا لمسح رموز QR",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "يمكنك منح إذن الكاميرا الآن أو اختيار صورة تحتوي على رمز QR من جهازك.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.78f),
                    textAlign = TextAlign.Center,
                )
                Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                    Text("السماح بالكاميرا")
                }
            }
        }

        // Top controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f)),
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "رجوع", tint = Color.White)
            }
            Text(
                text = "ماسح رمز QR",
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                fontWeight = FontWeight.Bold,
            )
            IconButton(
                onClick = {
                    val next = !torchOn
                    torchOn = next
                    runCatching { cameraRef?.cameraControl?.enableTorch(next) }
                },
                enabled = hasCameraPermission,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f)),
            ) {
                Icon(
                    imageVector = if (torchOn) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff,
                    contentDescription = "تبديل الفلاش",
                    tint = Color.White,
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SnackbarHost(hostState = snackbarHostState)
            Surface(
                color = glass.glassHigh.copy(alpha = 0.90f),
                shape = RoundedCornerShape(22.dp),
            ) {
                TextButton(
                    onClick = {
                        photoQrPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(19.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("اختيار صورة QR من المعرض")
                }
            }
        }
    }
}

@Composable
fun QrProfileModalDialog(
    displayName: String,
    username: String,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val glass = LocalWesalColors.current
    val appName = stringResource(id = R.string.app_name)
    val qrUri = remember(username) { QrCodeUtils.wesalUriFor(username) }
    val qrBitmap by produceState<Bitmap?>(initialValue = null, qrUri) {
        value = withContext(Dispatchers.Default) { QrCodeUtils.generateQrBitmap(qrUri, 480) }
    }

    Dialog(onDismissRequest = onDismiss) {
        FrostedGlassSurface(
            shape = RoundedCornerShape(WesalDimens.RadiusLg),
            containerColor = glass.glassHigh,
            elevation = 8.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.QrCode2, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("بطاقة QR لـ $displayName", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                Text("@$username", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                Surface(
                    shape = RoundedCornerShape(WesalDimens.RadiusMd),
                    color = Color.White,
                ) {
                    val readyQr = qrBitmap
                    if (readyQr != null) {
                        Image(
                            bitmap = readyQr.asImageBitmap(),
                            contentDescription = "رمز QR",
                            modifier = Modifier
                                .size(210.dp)
                                .padding(12.dp),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(210.dp)
                                .padding(12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            androidx.compose.material3.CircularProgressIndicator()
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        enabled = qrBitmap != null,
                        onClick = {
                            val bmp = qrBitmap ?: return@TextButton
                            scope.launch {
                                QrCodeUtils.shareQrCard(context, bmp, username, displayName, appName)
                                    .onFailure {
                                        Toast.makeText(context, "تعذر مشاركة بطاقة QR", Toast.LENGTH_SHORT).show()
                                    }
                            }
                        },
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("مشاركة")
                    }
                    TextButton(onClick = onDismiss) { Text("إغلاق") }
                }
            }
        }
    }
}
