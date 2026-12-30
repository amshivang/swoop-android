// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop

import android.content.Context
import android.util.Base64
import gg.amshivang.swoop.core.muse.MusePairingRecord
import gg.amshivang.swoop.link.PairingStore
import java.io.InputStream
import java.io.OutputStream
import java.security.Key
import java.security.KeyStoreSpi
import java.security.Provider
import java.security.ProviderException
import java.security.SecureRandom
import java.security.Security
import java.security.UnrecoverableKeyException
import java.security.cert.Certificate
import java.security.spec.AlgorithmParameterSpec
import java.util.Collections
import java.util.Date
import java.util.Enumeration
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyGeneratorSpi
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec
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
class PairingStoreTest {
    private val app = RuntimeEnvironment.getApplication()
    private val prefs by lazy { app.getSharedPreferences("pairing", Context.MODE_PRIVATE) }

    @Before
    fun setUp() {
        TestKeyStoreState.reset()
        Security.removeProvider(PROVIDER_NAME)
        Security.insertProviderAt(TestAndroidKeyStoreProvider(), 1)
        prefs.edit().clear().commit()
    }

    @After
    fun tearDown() {
        prefs.edit().clear().commit()
        Security.removeProvider(PROVIDER_NAME)
        TestKeyStoreState.reset()
    }

    @Test
    fun saveFallsBackToUnpersistedAndReplaysOnLoad() {
        val store = PairingStore(app)
        val first = record("acc-first", "ref-first")
        val second = record("acc-second", "ref-second")
        assertTrue(store.save(first))
        assertTrue(store.paired.value)

        TestKeyStoreState.failKeyRetrieval = true
        assertFalse(store.save(second))
        assertTrue(store.paired.value)

        // While Keystore remains unavailable, load returns the in-memory rotated record.
        assertEquals(second, store.load())
        assertTrue(store.paired.value)

        // Once Keystore recovers, load persists the pending record and a fresh store sees it.
        TestKeyStoreState.failKeyRetrieval = false
        assertEquals(second, store.load())
        assertEquals(second, PairingStore(app).load())
    }

    @Test
    fun saveFailureWhenUnpairedDoesNotQueueUnpersisted() {
        val store = PairingStore(app)
        TestKeyStoreState.failKeyGeneration = true
        assertFalse(store.save(record("acc", "ref")))
        assertFalse(store.paired.value)
        TestKeyStoreState.failKeyGeneration = false
        assertNull(store.load())
        assertFalse(prefs.contains(BLOB))
    }

    @Test
    fun corruptBase64IvAndJsonClearStoredPairing() {
        // Corrupt Base64
        prefs.edit().putString(BLOB, "!!!not-base64!!!").commit()
        var store = PairingStore(app)
        assertTrue(store.paired.value)
        assertNull(store.load())
        assertFalse(store.paired.value)
        assertFalse(prefs.contains(BLOB))

        // Blob too short (no ciphertext past 12-byte IV)
        prefs.edit().putString(BLOB, Base64.encodeToString(ByteArray(12), Base64.NO_WRAP)).commit()
        store = PairingStore(app)
        assertTrue(store.paired.value)
        assertNull(store.load())
        assertFalse(store.paired.value)
        assertFalse(prefs.contains(BLOB))

        // Valid ciphertext containing malformed JSON
        val key = SecretKeySpec(ByteArray(32) { (it + 1).toByte() }, "AES")
        TestKeyStoreState.keys[ALIAS] = key
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key) }
        val sealed = cipher.iv + cipher.doFinal("{not-json".encodeToByteArray())
        prefs.edit().putString(BLOB, Base64.encodeToString(sealed, Base64.NO_WRAP)).commit()
        store = PairingStore(app)
        assertTrue(store.paired.value)
        assertNull(store.load())
        assertFalse(store.paired.value)
        assertFalse(prefs.contains(BLOB))
    }

    @Test
    fun transientExceptionPreservesRecordWhilePermanentExceptionsClearIt() {
        val store = PairingStore(app)
        val saved = record("acc-saved", "ref-saved")
        assertTrue(store.save(saved))

        // Transient ProviderException returns null and preserves the blob for retry.
        TestKeyStoreState.failKeyRetrieval = true
        assertNull(store.load())
        assertTrue(store.paired.value)
        assertTrue(prefs.contains(BLOB))

        TestKeyStoreState.failKeyRetrieval = false
        assertEquals(saved, store.load())

        // Permanent AEADBadTagException (replaced key) clears the stored pairing.
        TestKeyStoreState.keys[ALIAS] = SecretKeySpec(ByteArray(32) { (it + 9).toByte() }, "AES")
        assertNull(store.load())
        assertFalse(store.paired.value)
        assertFalse(prefs.contains(BLOB))

        // Permanent UnrecoverableKeyException clears the stored pairing.
        assertTrue(store.save(saved))
        TestKeyStoreState.throwUnrecoverable = true
        assertNull(store.load())
        assertFalse(store.paired.value)
        assertFalse(prefs.contains(BLOB))
    }

    @Test
    fun clearRemovesStoredBlobAndUnpersistedRecord() {
        val store = PairingStore(app)
        assertTrue(store.save(record("acc-first", "ref-first")))
        TestKeyStoreState.failKeyRetrieval = true
        assertFalse(store.save(record("acc-pending", "ref-pending")))

        store.clear()
        TestKeyStoreState.failKeyRetrieval = false
        assertFalse(store.paired.value)
        assertFalse(prefs.contains(BLOB))
        assertNull(store.load())
        assertNull(PairingStore(app).load())
    }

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
        @Volatile var failKeyRetrieval = false
        @Volatile var throwUnrecoverable = false

        fun reset() {
            keys.clear()
            failKeyGeneration = false
            failKeyRetrieval = false
            throwUnrecoverable = false
        }
    }

    private class TestAndroidKeyStoreProvider : Provider(PROVIDER_NAME, 1.0, "Test KeyStore") {
        init {
            put("KeyStore.$PROVIDER_NAME", TestKeyStoreSpi::class.java.name)
            put("KeyGenerator.AES", TestAesKeyGeneratorSpi::class.java.name)
        }
    }

    class TestKeyStoreSpi : KeyStoreSpi() {
        override fun engineGetKey(alias: String, password: CharArray?): Key? {
            if (TestKeyStoreState.throwUnrecoverable) throw UnrecoverableKeyException("simulated key loss")
            if (TestKeyStoreState.failKeyRetrieval) throw ProviderException("simulated transient keystore error")
            return TestKeyStoreState.keys[alias]
        }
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
        private var alias = ALIAS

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
        const val ALIAS = "swoop.pairing"
        const val BLOB = "record"
    }
}
