// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import gg.amshivang.swoop.R
import gg.amshivang.swoop.core.pairing.PairingStart
import gg.amshivang.swoop.pairing.BlePairingPeripheral
import gg.amshivang.swoop.pairing.MacPairing
import gg.amshivang.swoop.pairing.PairingImport
import gg.amshivang.swoop.pairing.PairingService
import gg.amshivang.swoop.swoop
import gg.amshivang.swoop.ui.theme.BadgeTone
import gg.amshivang.swoop.ui.theme.BannerTone
import gg.amshivang.swoop.ui.theme.LocalPalette
import gg.amshivang.swoop.ui.theme.MetaActionRow
import gg.amshivang.swoop.ui.theme.MetaBadgeChip
import gg.amshivang.swoop.ui.theme.MetaBuyCtaButton
import gg.amshivang.swoop.ui.theme.MetaPageColumn
import gg.amshivang.swoop.ui.theme.MetaPromoBanner
import gg.amshivang.swoop.ui.theme.MetaRadioOptionCard
import gg.amshivang.swoop.ui.theme.MetaSecondaryButton
import gg.amshivang.swoop.ui.theme.MetaSectionHeader
import gg.amshivang.swoop.ui.theme.MetaSoftCard
import gg.amshivang.swoop.ui.theme.MetaSpace
import gg.amshivang.swoop.ui.theme.MetaSurfaceCard
import gg.amshivang.swoop.ui.theme.MetaTextInput
import gg.amshivang.swoop.ui.theme.MetaTopNavBar
import gg.amshivang.swoop.ui.theme.MetaType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch

private enum class ManualMethod { USB, BLE, FILE }

/**
 * USB Mac relay, Bluetooth LE, and pairing JSON file import (`#DEBT-02`, `#20`).
 */
@Composable
internal fun ManualPairing(onBack: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val palette = LocalPalette.current
    val scope = rememberCoroutineScope()

    var method by rememberSaveable { mutableStateOf(ManualMethod.USB) }
    var macJob by remember { mutableStateOf<Job?>(null) }
    var macState by remember { mutableStateOf<MacPairing.State?>(null) }
    var peripheral by remember { mutableStateOf<BlePairingPeripheral?>(null) }
    var token by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }

    var fileMessage by remember { mutableStateOf<String?>(null) }
    var fileIsError by remember { mutableStateOf(false) }
    var fileVerifiedVm by remember { mutableStateOf<String?>(null) }
    var importedUri by remember { mutableStateOf<Uri?>(null) }

    // Cancel active Mac relay and BLE advertiser on dispose and Back (#20).
    DisposableEffect(Unit) {
        onDispose {
            macJob?.cancel()
            peripheral?.stop()
        }
    }

    fun handleBack() {
        macJob?.cancel()
        macJob = null
        peripheral?.stop()
        peripheral = null
        onBack()
    }
    BackHandler { handleBack() }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        fileMessage = resources.getString(R.string.pair_checking)
        fileIsError = false
        fileVerifiedVm = null
        scope.launch {
            val result = PairingImport.import(context, uri)
            if (result is PairingImport.Result.Paired) {
                fileVerifiedVm = result.vmName
                fileIsError = false
                fileMessage = resources.getString(R.string.pair_ok, result.vmName)
                importedUri = uri
            } else {
                // Separate verified pairing from rotated tokens saved on AuthFailed/NoNetwork (#20).
                fileVerifiedVm = null
                fileIsError = true
                fileMessage = resources.getString(importText(result))
                importedUri = null
            }
        }
    }

    val paired by context.swoop.pairing.paired.collectAsState()
    val focus = LocalFocusManager.current

    fun startBle(afterRequest: Boolean, request: (Array<String>) -> Unit) {
        focus.clearFocus()
        val needed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            listOf(Manifest.permission.BLUETOOTH_ADVERTISE, Manifest.permission.BLUETOOTH_CONNECT)
                .filter { context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        } else {
            emptyList()
        }
        when (PairingStart.decide(token, needed.isEmpty(), afterRequest)) {
            PairingStart.INVALID -> problem = resources.getString(R.string.pair_ble_token_invalid)
            PairingStart.DENIED -> problem = resources.getString(R.string.pair_ble_permission)
            PairingStart.REQUEST -> request(needed.toTypedArray())
            PairingStart.START -> {
                problem = null
                peripheral?.stop()
                val next = BlePairingPeripheral(context, token.trim())
                peripheral = next
                try {
                    next.start()
                    if (next.state.value !is BlePairingPeripheral.State.Failed) token = ""
                } catch (_: SecurityException) {
                    next.stop()
                    problem = resources.getString(R.string.pair_ble_permission)
                }
            }
        }
    }

    val blePermissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        startBle(afterRequest = true) {}
    }

    val currentPeripheral = peripheral
    val bleState = currentPeripheral?.state?.collectAsState()?.value
    val bleRunning = bleState is BlePairingPeripheral.State.Advertising || bleState is BlePairingPeripheral.State.Connected
    val macRunning = macState == MacPairing.State.Waiting || macState == MacPairing.State.Advertising ||
        macState == MacPairing.State.Checking

    MetaPageColumn(scrollable = true, verticalSpacing = MetaSpace.base) {
        MetaTopNavBar(wordmark = stringResource(R.string.pair_title), onBack = ::handleBack)

        Column(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(MetaSpace.xs),
        ) {
            MetaRadioOptionCard(
                selected = method == ManualMethod.USB,
                onClick = {
                    if (!macRunning && !bleRunning) {
                        method = ManualMethod.USB
                        problem = null
                    }
                },
                enabled = !macRunning && !bleRunning,
                title = stringResource(R.string.pair_method_usb),
            )
            MetaRadioOptionCard(
                selected = method == ManualMethod.BLE,
                onClick = {
                    if (!macRunning && !bleRunning) {
                        method = ManualMethod.BLE
                        problem = null
                    }
                },
                enabled = !macRunning && !bleRunning,
                title = stringResource(R.string.pair_method_ble),
            )
            MetaRadioOptionCard(
                selected = method == ManualMethod.FILE,
                onClick = {
                    if (!macRunning && !bleRunning) {
                        method = ManualMethod.FILE
                        problem = null
                    }
                },
                enabled = !macRunning && !bleRunning,
                title = stringResource(R.string.pair_method_file),
            )
        }

        when (method) {
            ManualMethod.USB, ManualMethod.BLE -> {
                val useMac = method == ManualMethod.USB
                val status = macState
                if (useMac && status != null) {
                    val (bannerText, tone) = when (status) {
                        MacPairing.State.Waiting -> stringResource(R.string.mac_wait) to BannerTone.INFO
                        MacPairing.State.Advertising -> stringResource(R.string.mac_ready) to BannerTone.INFO
                        MacPairing.State.Checking -> stringResource(R.string.pair_checking) to BannerTone.INFO
                        MacPairing.State.Failed -> stringResource(R.string.mac_failed) to BannerTone.CRITICAL
                        MacPairing.State.Rejected -> stringResource(R.string.pair_error_auth) to BannerTone.CRITICAL
                        is MacPairing.State.Offline ->
                            (stringResource(R.string.pair_error_network) + " (" + status.reason + ")") to BannerTone.CRITICAL
                        MacPairing.State.Storage -> stringResource(R.string.mac_storage) to BannerTone.CRITICAL
                        is MacPairing.State.Paired -> stringResource(R.string.pair_ok, status.vm) to BannerTone.SUCCESS
                    }
                    MetaPromoBanner(text = bannerText, tone = tone)
                    if (status !is MacPairing.State.Paired) {
                        MetaSecondaryButton(
                            text = stringResource(if (macRunning) R.string.pair_ble_stop else R.string.mac_retry),
                            onClick = {
                                macJob?.cancel()
                                macJob = null
                                macState = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    return@MetaPageColumn
                }

                MetaSectionHeader(
                    overline = "01",
                    title = stringResource(if (useMac) R.string.mac_title else R.string.pair_ble_title),
                )

                if (currentPeripheral == null || bleState is BlePairingPeripheral.State.Failed || bleState is BlePairingPeripheral.State.Idle) {
                    MetaSurfaceCard {
                        Text(
                            text = stringResource(if (useMac) R.string.mac_body else R.string.pair_ble_body),
                            style = MetaType.bodyMd,
                            color = palette.ink,
                        )
                        if (useMac && paired) {
                            Text(stringResource(R.string.mac_existing), style = MetaType.bodySm, color = palette.ink2)
                            return@MetaSurfaceCard
                        }
                        val sdkPage = "https://gadgets.muse.ai/settings/sdk-tokens"
                        MetaActionRow(
                            title = stringResource(R.string.pair_sdk_open),
                            onClick = {
                                try {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(sdkPage)))
                                } catch (_: ActivityNotFoundException) {
                                    problem = sdkPage
                                }
                            },
                        )
                        MetaTextInput(
                            value = token,
                            onValueChange = {
                                token = it
                                problem = null
                            },
                            label = stringResource(R.string.pair_ble_token),
                            singleLine = true,
                            isError = problem != null,
                            helperText = problem,
                            visualTransformation = PasswordVisualTransformation(),
                        )
                        MetaBuyCtaButton(
                            text = stringResource(
                                when {
                                    token.isBlank() -> R.string.pair_ble_paste
                                    useMac -> R.string.mac_start
                                    else -> R.string.pair_ble_start
                                },
                            ),
                            onClick = {
                                if (token.isBlank()) {
                                    // Read plain text only on explicit request; never retain unrelated clipboard items.
                                    val pasted = try {
                                        val clip = context.getSystemService(ClipboardManager::class.java)?.primaryClip
                                        PairingStart.pasted(clip?.takeIf { it.itemCount == 1 }?.getItemAt(0)?.text)
                                    } catch (_: SecurityException) {
                                        null
                                    }
                                    if (pasted == null) {
                                        problem = resources.getString(R.string.pair_ble_token_invalid)
                                        return@MetaBuyCtaButton
                                    }
                                    token = pasted
                                }
                                if (useMac) {
                                    val sdk = PairingStart.pasted(token)
                                    if (sdk == null) {
                                        problem = resources.getString(R.string.pair_ble_token_invalid)
                                        return@MetaBuyCtaButton
                                    }
                                    focus.clearFocus()
                                    token = ""
                                    problem = null
                                    peripheral?.stop()
                                    peripheral = null
                                    macState = MacPairing.State.Waiting
                                    macJob?.cancel()
                                    macJob = scope.launch {
                                        val job = coroutineContext[Job]
                                        try {
                                            PairingService.duringSetup(context) {
                                                MacPairing(context).run(sdk) { if (job?.isActive == true) macState = it }
                                            }
                                        } catch (_: TimeoutCancellationException) {
                                            macState = MacPairing.State.Failed
                                        } catch (cancel: CancellationException) {
                                            throw cancel
                                        } catch (_: IllegalStateException) {
                                            macState = MacPairing.State.Failed
                                        } catch (_: SecurityException) {
                                            macState = MacPairing.State.Failed
                                        }
                                    }
                                } else {
                                    startBle(afterRequest = false) { blePermissions.launch(it) }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                } else if (bleState !is BlePairingPeripheral.State.Paired) {
                    MetaSecondaryButton(
                        text = stringResource(R.string.pair_ble_stop),
                        onClick = { currentPeripheral.stop() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                when (bleState) {
                    BlePairingPeripheral.State.Advertising ->
                        MetaPromoBanner(text = stringResource(R.string.pair_ble_waiting), tone = BannerTone.INFO)
                    BlePairingPeripheral.State.Connected ->
                        MetaPromoBanner(text = stringResource(R.string.pair_ble_connected), tone = BannerTone.INFO)
                    is BlePairingPeripheral.State.Paired ->
                        MetaPromoBanner(text = stringResource(R.string.pair_ok, bleState.vmName), tone = BannerTone.SUCCESS)
                    is BlePairingPeripheral.State.Failed -> if (problem == null) {
                        MetaPromoBanner(text = stringResource(R.string.pair_ble_failed, bleState.reason), tone = BannerTone.CRITICAL)
                    }
                    else -> Unit
                }
            }

            ManualMethod.FILE -> {
                MetaSectionHeader(overline = "02", title = stringResource(R.string.pair_file_title))
                MetaSurfaceCard {
                    Text(stringResource(R.string.pair_file_body), style = MetaType.bodyMd, color = palette.ink)
                    MetaPromoBanner(
                        text = stringResource(R.string.pair_file_warning),
                        tone = BannerTone.WARNING,
                    )
                    MetaBuyCtaButton(
                        text = stringResource(R.string.pair_import),
                        onClick = { filePicker.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "*/*")) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                fileMessage?.let { msg ->
                    if (fileVerifiedVm != null && !fileIsError) {
                        MetaSoftCard {
                            MetaBadgeChip(text = msg, tone = BadgeTone.SUCCESS)
                        }
                    } else {
                        MetaPromoBanner(
                            text = msg,
                            tone = if (fileIsError) BannerTone.CRITICAL else BannerTone.INFO,
                        )
                    }
                }

                importedUri?.let { uri ->
                    MetaSoftCard {
                        Text(stringResource(R.string.pair_delete_prompt), style = MetaType.bodySm, color = palette.ink)
                        MetaSecondaryButton(
                            text = stringResource(R.string.pair_delete),
                            onClick = {
                                scope.launch {
                                    val deleted = PairingImport.deleteSource(context, uri)
                                    fileIsError = !deleted
                                    fileVerifiedVm = null
                                    fileMessage = resources.getString(if (deleted) R.string.pair_deleted else R.string.pair_delete_failed)
                                    importedUri = null
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}
