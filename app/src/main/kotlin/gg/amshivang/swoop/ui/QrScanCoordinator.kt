// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.ui

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStoreOwner
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.moduleinstall.InstallStatusListener
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate.InstallState
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScanner
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import gg.amshivang.swoop.R
import gg.amshivang.swoop.core.pairing.PairingFile
import gg.amshivang.swoop.pairing.PairingImport
import gg.amshivang.swoop.pairing.QrImageDecoder
import java.lang.ref.WeakReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val QR_TAG = "QrPairing"
private const val MODULE_INSTALL_TIMEOUT_MS = 60_000L

data class QrScanUiState(
    val busy: Boolean = false,
    val statusMessage: String? = null,
    val isError: Boolean = false,
    val verifiedVmName: String? = null,
    val useCameraX: Boolean = false,
    val gmsFallbackNotice: Boolean = false,
)

/**
 * Retained QR scan and verification coordinator (`#20`, `Direction #1`).
 * Hosted in [ViewModel] so device rotation never drops an active Play Services `ModuleInstall`,
 * camera scan, or network verification, and keeps verified state separate from saved rotated tokens.
 */
class QrScanCoordinator : ViewModel() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(QrScanUiState())
    val state: StateFlow<QrScanUiState> = _state.asStateFlow()
    private var activeJob: Job? = null

    fun startGmsScan(activity: Activity?, context: Context) {
        if (_state.value.busy) return
        val appContext = context.applicationContext
        val activityRef = WeakReference(activity)
        _state.value = _state.value.copy(
            busy = true,
            statusMessage = null,
            isError = false,
            gmsFallbackNotice = false,
        )
        activeJob = scope.launch {
            try {
                val options = GmsBarcodeScannerOptions.Builder()
                    .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                    .enableAutoZoom()
                    .build()
                val checkScanner = GmsBarcodeScanning.getClient(appContext, options)
                val installFailure = ensureBarcodeModule(appContext, checkScanner) {
                    _state.value = _state.value.copy(
                        statusMessage = appContext.getString(R.string.qr_downloading),
                        isError = false,
                    )
                }
                if (installFailure != null) {
                    Log.w(QR_TAG, "QR scanner module install failed: $installFailure; falling back to CameraX")
                    _state.value = _state.value.copy(
                        busy = false,
                        useCameraX = true,
                        gmsFallbackNotice = true,
                        isError = false,
                        statusMessage = null,
                    )
                    return@launch
                }
                val host = activityRef.get()?.takeUnless { it.isFinishing || it.isDestroyed }
                if (host == null) {
                    Log.w(QR_TAG, "Activity unavailable before starting QR scan")
                    _state.value = _state.value.copy(busy = false, statusMessage = null, isError = false)
                    return@launch
                }
                val scanner = GmsBarcodeScanning.getClient(host, options)
                val barcode = scanner.startScan().awaitGms()
                val raw = barcode?.rawValue
                if (raw == null) {
                    Log.w(QR_TAG, "QR scanner completed without a QR payload")
                    _state.value = _state.value.copy(
                        busy = false,
                        statusMessage = appContext.getString(R.string.qr_error),
                        isError = true,
                    )
                    return@launch
                }
                verifyAndPair(appContext, raw)
            } catch (e: CancellationException) {
                _state.value = _state.value.copy(busy = false, statusMessage = null, isError = false)
                throw e
            } catch (e: Exception) {
                if (isScannerCancellation(e)) {
                    _state.value = _state.value.copy(busy = false, statusMessage = null, isError = false)
                    return@launch
                }
                Log.w(QR_TAG, "GMS QR scanner unavailable (${scannerErrorReason(e)}); switching to CameraX", e)
                _state.value = _state.value.copy(
                    busy = false,
                    useCameraX = true,
                    gmsFallbackNotice = true,
                    isError = false,
                    statusMessage = null,
                )
            }
        }
    }

    fun openCameraX() {
        if (_state.value.busy) return
        _state.value = _state.value.copy(
            useCameraX = true,
            isError = false,
            statusMessage = null,
        )
    }

    fun closeCameraX() {
        _state.value = _state.value.copy(useCameraX = false)
    }

    fun submitRawQr(context: Context, raw: String) {
        if (_state.value.busy) return
        val appContext = context.applicationContext
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            _state.value = _state.value.copy(
                isError = true,
                verifiedVmName = null,
                statusMessage = appContext.getString(R.string.qr_paste_empty),
            )
            return
        }
        activeJob = scope.launch {
            verifyAndPair(appContext, trimmed)
        }
    }

    fun submitImageUri(context: Context, uri: Uri) {
        if (_state.value.busy) return
        val appContext = context.applicationContext
        activeJob = scope.launch {
            _state.value = _state.value.copy(
                busy = true,
                isError = false,
                verifiedVmName = null,
                statusMessage = appContext.getString(R.string.pair_checking),
            )
            val decoded = QrImageDecoder.decodeFromUri(appContext, uri)
            if (decoded == null) {
                _state.value = _state.value.copy(
                    busy = false,
                    isError = true,
                    verifiedVmName = null,
                    statusMessage = appContext.getString(R.string.qr_image_no_code),
                )
                return@launch
            }
            verifyAndPair(appContext, decoded)
        }
    }

    fun resetFeedback() {
        if (_state.value.busy) return
        _state.value = QrScanUiState()
    }

    private suspend fun verifyAndPair(appContext: Context, raw: String) {
        _state.value = _state.value.copy(
            busy = true,
            isError = false,
            verifiedVmName = null,
            statusMessage = appContext.getString(R.string.pair_checking),
        )
        try {
            val result = PairingImport.importBytes(appContext, raw.toByteArray(Charsets.UTF_8), newOnly = true)
            if (result is PairingImport.Result.Paired) {
                _state.value = _state.value.copy(
                    busy = false,
                    isError = false,
                    useCameraX = false,
                    gmsFallbackNotice = false,
                    verifiedVmName = result.vmName,
                    statusMessage = appContext.getString(R.string.pair_ok, result.vmName),
                )
            } else {
                // Keep verifiedVmName null even if rotated tokens were saved on AuthFailed/NoNetwork (#20).
                _state.value = _state.value.copy(
                    busy = false,
                    isError = true,
                    verifiedVmName = null,
                    statusMessage = appContext.getString(importText(result)),
                )
            }
        } catch (e: CancellationException) {
            _state.value = _state.value.copy(busy = false)
            throw e
        }
    }

    override fun onCleared() {
        activeJob?.cancel()
        scope.cancel()
        super.onCleared()
    }

    internal fun releaseLocal() = onCleared()
}

@Composable
internal fun rememberQrScanCoordinator(): QrScanCoordinator {
    val owner = LocalActivity.current as? ViewModelStoreOwner
    if (owner != null) {
        return remember(owner) { ViewModelProvider(owner)[QrScanCoordinator::class.java] }
    }
    val local = remember { QrScanCoordinator() }
    DisposableEffect(local) { onDispose { local.releaseLocal() } }
    return local
}

internal fun importText(result: PairingImport.Result) = when (result) {
    is PairingImport.Result.Paired -> R.string.pair_ok
    PairingImport.Result.Storage -> R.string.mac_storage
    PairingImport.Result.Unreadable -> R.string.pair_error_unreadable
    PairingImport.Result.AuthFailed -> R.string.pair_error_auth
    PairingImport.Result.NoNetwork -> R.string.pair_error_network
    is PairingImport.Result.Rejected -> when (result.reason) {
        PairingFile.Reason.TOO_LARGE -> R.string.pair_error_too_large
        PairingFile.Reason.NOT_JSON -> R.string.pair_error_not_json
        PairingFile.Reason.MISSING_FIELD -> R.string.pair_error_missing
        PairingFile.Reason.HOST_NOT_ALLOWED -> R.string.pair_error_host
    }
}

private suspend fun ensureBarcodeModule(
    appContext: Context,
    scanner: GmsBarcodeScanner,
    onDownloading: () -> Unit,
): String? {
    val client = ModuleInstall.getClient(appContext)
    val available = try {
        client.areModulesAvailable(scanner).awaitGms()?.areModulesAvailable()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(QR_TAG, "Module availability check failed; trying direct scan", e)
        return null
    }
    if (available != false) return null

    onDownloading()
    val terminal = CompletableDeferred<ModuleInstallStatusUpdate>()
    val listener = InstallStatusListener { update ->
        when (update.installState) {
            InstallState.STATE_COMPLETED,
            InstallState.STATE_FAILED,
            InstallState.STATE_CANCELED,
            -> terminal.complete(update)
        }
    }
    try {
        val request = ModuleInstallRequest.newBuilder()
            .addApi(scanner)
            .setListener(listener)
            .build()
        val response = client.installModules(request).awaitGms()
        if (response?.areModulesAlreadyInstalled() == true) return null
        val update = withTimeoutOrNull(MODULE_INSTALL_TIMEOUT_MS) { terminal.await() }
            ?: return "module-timeout"
        return when (update.installState) {
            InstallState.STATE_COMPLETED -> null
            InstallState.STATE_CANCELED -> "module-canceled"
            else -> "module-${update.errorCode}"
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(QR_TAG, "Module install request failed", e)
        return scannerErrorReason(e)
    } finally {
        runCatching { client.unregisterListener(listener) }
    }
}

private suspend fun <T> Task<T>.awaitGms(): T? = suspendCancellableCoroutine { cont ->
    addOnCompleteListener { task ->
        if (!cont.isActive) return@addOnCompleteListener
        when {
            task.isCanceled -> cont.cancel()
            task.isSuccessful -> cont.resume(task.result)
            else -> cont.resumeWithException(task.exception ?: IllegalStateException("GMS task failed"))
        }
    }
}

internal fun isScannerCancellation(error: Throwable): Boolean =
    error is MlKitException && error.errorCode == MlKitException.CODE_SCANNER_CANCELLED

internal fun scannerErrorReason(error: Throwable): String = when (error) {
    is MlKitException -> "MLKit ${error.errorCode}"
    is ApiException -> "GMS ${error.statusCode}"
    else -> error.javaClass.simpleName
}
