// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Status
import com.google.mlkit.common.MlKitException
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import gg.amshivang.swoop.core.pairing.PairingFile
import gg.amshivang.swoop.pairing.PairingImport
import gg.amshivang.swoop.pairing.QrImageDecoder
import gg.amshivang.swoop.ui.isScannerCancellation
import gg.amshivang.swoop.ui.scannerErrorReason
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class QrImportTest {
    @Test fun rejectsWebLinks() = rejected("https://example.org", PairingFile.Reason.NOT_JSON)

    @Test fun rejectsMissingRequiredFieldsBeforeConnecting() = rejected(
        """{"node_id":"fake","access_token":"fake","sdk_token":"mgst_fakefakefake"}""",
        PairingFile.Reason.MISSING_FIELD,
    )

    @Test fun rejectsOtherHostsBeforeConnecting() = rejected(
        """{"node_id":"fake","access_token":"fake","refresh_token":"fake","sdk_token":"mgst_fakefakefake","api_url":"https://example.org"}""",
        PairingFile.Reason.HOST_NOT_ALLOWED,
    )

    @Test fun rejectsUntrustedNoiseHostBeforeConnecting() = rejected(
        """{"node_id":"fake","access_token":"fake","refresh_token":"fake","sdk_token":"mgst_fakefakefake","noise_host":"evil.example"}""",
        PairingFile.Reason.HOST_NOT_ALLOWED,
    )

    @Test fun parsesMusePairQrJsonWithAllNineFields() {
        val payload = """{"access_token":"fake-access","api_url":"https://api.muse.ai","api_url_v2":"https://hatch-api.meta.ai","node_id":"gadget-0a1b2c","noise_host":"hatch.metaaivm.com","preferred_vm_id":"vm-abc","refresh_token":"fake-refresh","sdk_token":"mgst_fakefakefake","username":"muse-user"}"""
        val parsed = PairingFile.parse(payload.toByteArray(Charsets.UTF_8)) as PairingFile.Result.Ok
        assertEquals("gadget-0a1b2c", parsed.record.nodeId)
        assertEquals("fake-access", parsed.record.accessToken)
        assertEquals("fake-refresh", parsed.record.refreshToken)
        assertEquals("mgst_fakefakefake", parsed.record.sdkToken)
        assertEquals("muse-user", parsed.record.username)
        assertEquals("https://api.muse.ai", parsed.record.apiUrl)
        assertEquals("https://hatch-api.meta.ai", parsed.record.apiUrlV2)
        assertEquals("hatch.metaaivm.com", parsed.record.noiseHost)
        assertEquals("vm-abc", parsed.record.preferredVmId)
    }

    @Test fun formatsScannerErrorsSafelyWithoutSecrets() {
        val cancelled = MlKitException("cancelled", MlKitException.CODE_SCANNER_CANCELLED)
        assertTrue(isScannerCancellation(cancelled))
        val unavailable = MlKitException("module missing", MlKitException.UNAVAILABLE)
        assertFalse(isScannerCancellation(unavailable))
        assertEquals("MLKit ${MlKitException.UNAVAILABLE}", scannerErrorReason(unavailable))
        assertEquals("GMS 17", scannerErrorReason(ApiException(Status(17))))
        assertEquals("IllegalStateException", scannerErrorReason(IllegalStateException("secret-message-not-shown")))
    }

    @Test fun decodesStandardAndInvertedQrBitmapsWithZxing() {
        val payload = """{"node_id":"gadget-qr","access_token":"acc","refresh_token":"ref"}"""
        val standard = renderQr(payload, invert = false)
        assertEquals(payload, QrImageDecoder.decodeFromBitmap(standard))
        standard.recycle()

        val inverted = renderQr(payload, invert = true)
        assertEquals(payload, QrImageDecoder.decodeFromBitmap(inverted))
        inverted.recycle()

        val blank = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        assertNull(QrImageDecoder.decodeFromBitmap(blank))
        blank.recycle()
    }

    @Test fun decodesQrImageFromContentUri() = runBlocking {
        val app = RuntimeEnvironment.getApplication()
        val payload = """{"node_id":"gadget-uri","access_token":"acc","refresh_token":"ref"}"""
        val bitmap = renderQr(payload, invert = false)
        val file = File(app.cacheDir, "qr-test.png")
        try {
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
            assertEquals(payload, QrImageDecoder.decodeFromUri(app, Uri.fromFile(file)))
        } finally {
            file.delete()
        }
    }

    private fun renderQr(text: String, invert: Boolean): Bitmap {
        val size = 240
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
        val fg = if (invert) Color.WHITE else Color.BLACK
        val bg = if (invert) Color.BLACK else Color.WHITE
        return Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply {
            for (y in 0 until size) {
                for (x in 0 until size) {
                    setPixel(x, y, if (matrix[x, y]) fg else bg)
                }
            }
        }
    }

    private fun rejected(code: String, reason: PairingFile.Reason) = runBlocking {
        val result = PairingImport.importBytes(RuntimeEnvironment.getApplication(), code.toByteArray(Charsets.UTF_8), newOnly = true)
        assertEquals(reason, (result as PairingImport.Result.Rejected).reason)
    }
}
