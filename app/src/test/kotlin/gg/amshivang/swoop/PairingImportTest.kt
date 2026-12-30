// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop

import gg.amshivang.swoop.core.muse.MusePairingRecord
import gg.amshivang.swoop.core.pairing.PairingCheck
import gg.amshivang.swoop.core.pairing.PairingFile
import gg.amshivang.swoop.pairing.PairingImport
import java.io.InputStream
import java.io.OutputStream
import java.security.Key
import java.security.KeyStore
import java.security.KeyStoreSpi
import java.security.Provider
import java.security.ProviderException
import java.security.SecureRandom
import java.security.Security
import java.security.cert.Certificate
import java.security.spec.AlgorithmParameterSpec
import java.util.Collections
import java.util.Date
import java.util.Enumeration
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.KeyGenerator
import javax.crypto.KeyGeneratorSpi
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class PairingImportTest {
    private val app = RuntimeEnvironment.getApplication()

    @Before
    fun installTestKeyStore() {
        TestKeyStoreState.reset()
        Security.removeProvider(PROVIDER_NAME)
        Security.insertProviderAt(TestAndroidKeyStoreProvider(), 1)
        app.swoop.pairing.clear()
    }

    @After
    fun removeTestKeyStore() {
        app.swoop.pairing.clear()
        Security.removeProvider(PROVIDER_NAME)
        TestKeyStoreState.reset()
    }

    @Test
    fun okSavesVerifiedRecordAndReturnsPaired() = runBlocking {
        val raw = validJson("acc-init", "ref-init")
        val verified = record("acc-verified", "ref-verified")
        val result = PairingImport.importBytes(app, raw, newOnly = true) {
            PairingCheck.Result.Ok(verified, "Studio VM")
        }
        assertEquals(PairingImport.Result.Paired("Studio VM"), result)
        assertTrue(app.swoop.pairing.paired.value)
        assertEquals(verified, app.swoop.pairing.load())
    }

    @Test
    fun authFailedPreservesRotatedTokens() = runBlocking {
        val raw = validJson("acc-init", "ref-init")
        val rotated = record("acc-rotated-auth", "ref-rotated-auth")
        val result = PairingImport.importBytes(app, raw, newOnly = true) {
            PairingCheck.Result.AuthFailed(rotated)
        }
        assertEquals(PairingImport.Result.AuthFailed, result)
        assertTrue(app.swoop.pairing.paired.value)
        assertEquals(rotated, app.swoop.pairing.load())
    }

    @Test
    fun noNetworkPreservesRotatedTokens() = runBlocking {
        val raw = validJson("acc-init", "ref-init")
        val rotated = record("acc-rotated-net", "ref-rotated-net")
        val result = PairingImport.importBytes(app, raw, newOnly = true) {
            PairingCheck.Result.NoNetwork(rotated)
        }
        assertEquals(PairingImport.Result.NoNetwork, result)
        assertTrue(app.swoop.pairing.paired.value)
        assertEquals(rotated, app.swoop.pairing.load())
    }

    @Test
    fun authFailedWithoutRotatedTokensDoesNotWritePairing() = runBlocking {
        val result = PairingImport.importBytes(app, validJson("acc", "ref"), newOnly = true) {
            PairingCheck.Result.AuthFailed(rotated = null)
        }
        assertEquals(PairingImport.Result.AuthFailed, result)
        assertFalse(app.swoop.pairing.paired.value)
        assertNull(app.swoop.pairing.load())
    }

    @Test
    fun failedVerifyWithRotatedDoesNotOverwriteExistingPairing() = runBlocking {
        val existing = record("acc-existing", "ref-existing")
        assertTrue(app.swoop.pairing.saveNew(existing))

        val rotated = record("acc-rotated-late", "ref-rotated-late")
        val authResult = PairingImport.importBytes(app, validJson("acc-new", "ref-new"), newOnly = false) {
            PairingCheck.Result.AuthFailed(rotated)
        }
        assertEquals(PairingImport.Result.AuthFailed, authResult)
        assertTrue(app.swoop.pairing.paired.value)
        assertEquals(existing, app.swoop.pairing.load())

        val netResult = PairingImport.importBytes(app, validJson("acc-new2", "ref-new2"), newOnly = true) {
            PairingCheck.Result.NoNetwork(rotated)
        }
        assertEquals(PairingImport.Result.NoNetwork, netResult)
        assertTrue(app.swoop.pairing.paired.value)
        assertEquals(existing, app.swoop.pairing.load())
    }

    @Test
    fun saveNewFailureWhenAlreadyPairedReturnsStorageAndPreservesExisting() = runBlocking {
        val first = record("acc-first", "ref-first")
        assertTrue(app.swoop.pairing.saveNew(first))

        val second = record("acc-second", "ref-second")
        val result = PairingImport.importBytes(app, validJson("acc-new", "ref-new"), newOnly = true) {
            PairingCheck.Result.Ok(second, "Second VM")
        }
        assertEquals(PairingImport.Result.Storage, result)
        assertEquals(first, app.swoop.pairing.load())
    }

    @Test
    fun keystoreFailureDuringSaveNewReturnsStorage() = runBlocking {
        TestKeyStoreState.failKeyGeneration = true
        val result = PairingImport.importBytes(app, validJson("acc", "ref"), newOnly = true) {
            PairingCheck.Result.Ok(it, "VM")
        }
        assertEquals(PairingImport.Result.Storage, result)
        assertFalse(app.swoop.pairing.paired.value)
    }

    @Test
    fun jsonRejectionsShortCircuitBeforeVerify() = runBlocking {
        var verifiedCalls = 0
        val cases = listOf(
            ByteArray(PairingFile.MAX_BYTES + 1) { 'a'.code.toByte() } to PairingFile.Reason.TOO_LARGE,
            "not-json".toByteArray() to PairingFile.Reason.NOT_JSON,
            """{"node_id":"n"}""".toByteArray() to PairingFile.Reason.MISSING_FIELD,
            """{"node_id":"n","access_token":"a","refresh_token":"r","api_url":"https://evil.example"}""".toByteArray()
                to PairingFile.Reason.HOST_NOT_ALLOWED,
        )
        for ((payload, expectedReason) in cases) {
            val result = PairingImport.importBytes(app, payload, newOnly = true) {
                verifiedCalls++
                PairingCheck.Result.Ok(it, "Unexpected")
            }
            assertEquals(PairingImport.Result.Rejected(expectedReason), result)
        }
        assertEquals(0, verifiedCalls)
    }

    private fun validJson(access: String, refresh: String): ByteArray =
        """{"node_id":"gadget-010203","access_token":"$access","refresh_token":"$refresh"}""".toByteArray(Charsets.UTF_8)

    private fun record(access: String, refresh: String) = MusePairingRecord(
        nodeId = "gadget-010203",
        accessToken = access,
        refreshToken = refresh,
        apiUrl = "https://api.muse.ai",
        apiUrlV2 = "https://hatch-api.meta.ai",
        noiseHost = "hatch.metaaivm.com",
    )

    private object TestKeyStoreState {
        val keys = ConcurrentHashMap<String, Key>()
        @Volatile var failKeyGeneration = false

        fun reset() {
            keys.clear()
            failKeyGeneration = false
        }
    }

    private class TestAndroidKeyStoreProvider : Provider(PROVIDER_NAME, 1.0, "Test KeyStore") {
        init {
            put("KeyStore.$PROVIDER_NAME", TestKeyStoreSpi::class.java.name)
            put("KeyGenerator.AES", TestAesKeyGeneratorSpi::class.java.name)
        }
    }

    class TestKeyStoreSpi : KeyStoreSpi() {
        override fun engineGetKey(alias: String, password: CharArray?): Key? = TestKeyStoreState.keys[alias]
        override fun engineGetCertificateChain(alias: String): Array<Certificate>? = null
        override fun engineGetCertificate(alias: String): Certificate? = null
        override fun engineGetCreationDate(alias: String): Date? = null
        override fun engineSetKeyEntry(alias: String, key: Key, password: CharArray?, chain: Array<out Certificate>?) {
            TestKeyStoreState.keys[alias] = key
        }
        override fun engineSetKeyEntry(alias: String, key: ByteArray, chain: Array<out Certificate>?) = Unit
        override fun engineSetCertificateEntry(alias: String, cert: Certificate) = Unit
        override fun engineDeleteEntry(alias: String) {
            TestKeyStoreState.keys.remove(alias)
        }
        override fun engineAliases(): Enumeration<String> = Collections.enumeration(TestKeyStoreState.keys.keys)
        override fun engineContainsAlias(alias: String): Boolean = TestKeyStoreState.keys.containsKey(alias)
        override fun engineSize(): Int = TestKeyStoreState.keys.size
        override fun engineIsKeyEntry(alias: String): Boolean = TestKeyStoreState.keys.containsKey(alias)
        override fun engineIsCertificateEntry(alias: String): Boolean = false
        override fun engineGetCertificateAlias(cert: Certificate): String? = null
        override fun engineStore(stream: OutputStream?, password: CharArray?) = Unit
        override fun engineLoad(stream: InputStream?, password: CharArray?) = Unit
    }

    class TestAesKeyGeneratorSpi : KeyGeneratorSpi() {
        private var alias = "swoop.pairing"

        override fun engineInit(random: SecureRandom) = Unit
        override fun engineInit(params: AlgorithmParameterSpec, random: SecureRandom) {
            runCatching {
                val method = params.javaClass.getMethod("getKeystoreAlias")
                (method.invoke(params) as? String)?.let { alias = it }
            }
        }
        override fun engineInit(keysize: Int, random: SecureRandom) = Unit
        override fun engineGenerateKey(): SecretKey {
            if (TestKeyStoreState.failKeyGeneration) throw ProviderException("simulated keystore failure")
            val raw = ByteArray(32) { (it + 1).toByte() }
            return SecretKeySpec(raw, "AES").also { TestKeyStoreState.keys[alias] = it }
        }
    }

    private companion object {
        const val PROVIDER_NAME = "AndroidKeyStore"
    }
}
