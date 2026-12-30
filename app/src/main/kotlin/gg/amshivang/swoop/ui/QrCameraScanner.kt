// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.ui

import android.Manifest
import android.content.pm.PackageManager
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import gg.amshivang.swoop.R
import gg.amshivang.swoop.ui.theme.BannerTone
import gg.amshivang.swoop.ui.theme.LocalPalette
import gg.amshivang.swoop.ui.theme.MetaBuyCtaButton
import gg.amshivang.swoop.ui.theme.MetaPromoBanner
import gg.amshivang.swoop.ui.theme.MetaRadius
import gg.amshivang.swoop.ui.theme.MetaSecondaryButton
import gg.amshivang.swoop.ui.theme.MetaShapes
import gg.amshivang.swoop.ui.theme.MetaSoftCard
import gg.amshivang.swoop.ui.theme.MetaSpace
import gg.amshivang.swoop.ui.theme.MetaType
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Embedded GMS-free CameraX + ZXing QR scanner (`Direction #1`) for AOSP/LineageOS GSI builds
 * or devices where Play Services `barcode_ui` is unavailable.
 */
@Composable
internal fun QrCameraScanner(
    enabled: Boolean,
    onScanned: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val palette = LocalPalette.current
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED,
        )
    }
    var cameraFailed by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
    }

    if (!hasPermission) {
        MetaSoftCard(modifier = modifier) {
            Text(stringResource(R.string.qr_camerax_permission), style = MetaType.bodySm, color = palette.ink)
            MetaBuyCtaButton(
                text = stringResource(R.string.qr_camerax_allow),
                onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                modifier = Modifier.fillMaxWidth(),
            )
            MetaSecondaryButton(
                text = stringResource(R.string.qr_camerax_close),
                onClick = onClose,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        return
    }

    if (cameraFailed) {
        Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(MetaSpace.sm)) {
            MetaPromoBanner(
                text = stringResource(R.string.qr_camerax_unavailable),
                tone = BannerTone.WARNING,
            )
            MetaSecondaryButton(
                text = stringResource(R.string.qr_camerax_close),
                onClick = onClose,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        return
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    val latestOnScanned by rememberUpdatedState(onScanned)
    val latestEnabled by rememberUpdatedState(enabled)
    val analyzerExecutor = remember { Executors.newSingleThreadExecutor() }
    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    val delivered = remember { AtomicBoolean(false) }
    LaunchedEffect(enabled) {
        if (enabled) delivered.set(false)
    }

    DisposableEffect(lifecycleOwner, previewView) {
        val future = ProcessCameraProvider.getInstance(context)
        val mainExecutor = ContextCompat.getMainExecutor(context)
        var provider: ProcessCameraProvider? = null
        var disposed = false
        val buffers = DecodeBuffers()
        val reader = MultiFormatReader().apply {
            setHints(
                mapOf(
                    DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                    DecodeHintType.TRY_HARDER to true,
                ),
            )
        }
        val listener = Runnable {
            if (disposed) return@Runnable
            runCatching {
                val cameraProvider = future.get()
                if (disposed) return@runCatching
                provider = cameraProvider
                if (!cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                    cameraFailed = true
                    return@runCatching
                }
                val preview = Preview.Builder().build().apply {
                    surfaceProvider = previewView.surfaceProvider
                }
                val resolutionSelector = ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            Size(1280, 720),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                        ),
                    )
                    .build()
                val analysis = ImageAnalysis.Builder()
                    .setResolutionSelector(resolutionSelector)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                    .build()
                analysis.setAnalyzer(analyzerExecutor) { image ->
                    if (!latestEnabled) {
                        image.close()
                        return@setAnalyzer
                    }
                    decodeProxy(image, reader, buffers)?.let { code ->
                        if (latestEnabled && delivered.compareAndSet(false, true)) {
                            mainExecutor.execute { latestOnScanned(code) }
                        }
                    }
                }
                if (disposed) return@runCatching
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    analysis,
                )
            }.onFailure {
                if (!disposed) cameraFailed = true
            }
        }
        future.addListener(listener, mainExecutor)
        onDispose {
            disposed = true
            runCatching { provider?.unbindAll() }
            analyzerExecutor.shutdown()
        }
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(MetaSpace.sm)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.1f)
                .clip(MetaShapes.softCard)
                .background(Color.Black, MetaShapes.softCard)
                .border(1.dp, palette.hairlineSoft, MetaShapes.softCard),
            contentAlignment = Alignment.Center,
        ) {
            AndroidView(
                factory = { previewView },
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .size(196.dp)
                    .border(2.dp, palette.primarySoft, RoundedCornerShape(MetaRadius.xl)),
            )
        }
        Text(stringResource(R.string.qr_camerax_hint), style = MetaType.caption, color = palette.ink2)
        MetaSecondaryButton(
            text = stringResource(R.string.qr_camerax_close),
            onClick = onClose,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Reusable Y-plane scratch buffers owned exclusively by the single-threaded analyzer executor. */
private class DecodeBuffers {
    private var yBytes = ByteArray(0)
    private var rowBuffer = ByteArray(0)

    fun y(size: Int): ByteArray {
        if (yBytes.size < size) yBytes = ByteArray(size)
        return yBytes
    }

    fun row(size: Int): ByteArray {
        if (rowBuffer.size < size) rowBuffer = ByteArray(size)
        return rowBuffer
    }
}

private fun decodeProxy(image: ImageProxy, reader: MultiFormatReader, buffers: DecodeBuffers): String? {
    try {
        if (image.planes.isEmpty()) return null
        val yPlane = image.planes[0]
        val w = image.width
        val h = image.height
        if (w <= 0 || h <= 0) return null
        val rowStride = yPlane.rowStride
        val pixelStride = yPlane.pixelStride
        val buffer = yPlane.buffer
        buffer.rewind()
        val ySize = w * h
        val yBytes = buffers.y(ySize)
        if (pixelStride == 1 && rowStride == w) {
            buffer.get(yBytes, 0, minOf(buffer.remaining(), ySize))
        } else {
            val rowBuffer = buffers.row(rowStride)
            for (y in 0 until h) {
                val remaining = buffer.remaining()
                if (remaining <= 0) break
                val toRead = minOf(rowStride, remaining)
                buffer.get(rowBuffer, 0, toRead)
                val destOffset = y * w
                if (pixelStride == 1) {
                    System.arraycopy(rowBuffer, 0, yBytes, destOffset, minOf(w, toRead))
                } else {
                    for (x in 0 until w) {
                        val srcIdx = x * pixelStride
                        if (srcIdx < toRead) yBytes[destOffset + x] = rowBuffer[srcIdx]
                    }
                }
            }
        }
        val source = PlanarYUVLuminanceSource(yBytes, w, h, 0, 0, w, h, false)
        return try {
            reader.decodeWithState(BinaryBitmap(HybridBinarizer(source))).text
        } catch (_: ReaderException) {
            reader.reset()
            try {
                reader.decodeWithState(BinaryBitmap(HybridBinarizer(source.invert()))).text
            } catch (_: ReaderException) {
                reader.reset()
                null
            }
        }
    } finally {
        image.close()
    }
}
