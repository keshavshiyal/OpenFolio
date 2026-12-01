package com.openfolio.core.data.local

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.AlgorithmParameters
import java.security.InvalidAlgorithmParameterException
import java.security.Key
import java.security.SecureRandom
import java.security.spec.AlgorithmParameterSpec
import javax.crypto.Cipher
import javax.crypto.CipherSpi
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalFileCryptoTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun testKey(): SecretKey {
        val raw = ByteArray(32) { i -> (i + 1).toByte() }
        return SecretKeySpec(raw, "AES")
    }

    @Test
    fun chunkedEncryptionRoundTripsMultiChunkPayloadWithoutHoldingPlaintextOnDisk() {
        val crypto = LocalFileCrypto(keyProvider = ::testKey)
        val payload = ByteArray(150 * 1024 + 313) { i -> ((i * 31 + 7) and 0xFF).toByte() }
        val file = tempFolder.newFile("statement.pdf")

        crypto.encryptingOutputStream(FileOutputStream(file)).use { out ->
            out.write(payload)
            out.flush()
        }

        assertTrue(crypto.isEncrypted(file))
        val onDiskPrefix = file.readBytes().copyOfRange(0, 16).decodeToString()
        assertEquals("OPENFOLIO_ENC_V1", onDiskPrefix)

        val decrypted = crypto.openPlaintextInputStream(file).use { it.readBytes() }
        assertArrayEquals(payload, decrypted)
    }

    @Test
    fun zeroByteEncryptionRoundTripsSafely() {
        val crypto = LocalFileCrypto(keyProvider = ::testKey)
        val file = tempFolder.newFile("empty.txt")

        crypto.encryptingOutputStream(FileOutputStream(file)).use { out ->
            out.flush()
        }

        assertTrue(crypto.isEncrypted(file))
        val decrypted = crypto.openPlaintextInputStream(file).use { it.readBytes() }
        assertEquals(0, decrypted.size)
    }

    @Test
    fun legacyPlaintextFilesReadTransparently() {
        val crypto = LocalFileCrypto(keyProvider = ::testKey)
        val plain = "Date,Symbol,Qty,Price\n2024-01-15,TCS,5,3900\n".toByteArray()
        val file = tempFolder.newFile("legacy.csv")
        file.writeBytes(plain)

        assertFalse(crypto.isEncrypted(file))
        val actual = crypto.openPlaintextInputStream(file).use { it.readBytes() }
        assertArrayEquals(plain, actual)
    }

    @Test(expected = IOException::class)
    fun tamperedCiphertextFailsGcmAuthentication() {
        val crypto = LocalFileCrypto(keyProvider = ::testKey)
        val file = tempFolder.newFile("tampered.bin")
        crypto.encryptingOutputStream(FileOutputStream(file)).use { out ->
            out.write("Sensitive statement data 1234567890".toByteArray())
        }

        val bytes = file.readBytes()
        bytes[bytes.size - 5] = (bytes[bytes.size - 5].toInt() xor 0xFF).toByte()
        file.writeBytes(bytes)

        crypto.openPlaintextInputStream(file).use { it.readBytes() }
    }

    @Test(expected = IOException::class)
    fun truncatedEncryptedFileFailsWithoutReturningPartialData() {
        val crypto = LocalFileCrypto(keyProvider = ::testKey)
        val file = tempFolder.newFile("truncated.bin")
        crypto.encryptingOutputStream(FileOutputStream(file)).use { out ->
            out.write(ByteArray(90 * 1024) { 0x2A })
        }

        val bytes = file.readBytes()
        file.writeBytes(bytes.copyOfRange(0, bytes.size - 32))

        val out = ByteArrayOutputStream()
        crypto.openPlaintextInputStream(file).use { input ->
            input.copyTo(out)
        }
    }

    @Test
    fun withDecryptedTempFileCreatesReadableSeekableCopyAndWipesItAfterBlock() {
        val crypto = LocalFileCrypto(keyProvider = ::testKey)
        val source = tempFolder.newFile("doc.pdf")
        val scratch = tempFolder.newFolder("dec_tmp")
        val expected = "PDF_HEADER_AND_BODY".toByteArray()
        crypto.encryptingOutputStream(FileOutputStream(source)).use { it.write(expected) }

        var capturedTemp: File? = null
        val readContent = crypto.withDecryptedTempFile(source, scratch, "pdf") { readable ->
            capturedTemp = readable
            assertNotSame(source, readable)
            assertTrue(readable.exists())
            assertEquals("pdf", readable.extension)
            readable.readBytes()
        }

        assertArrayEquals(expected, readContent)
        assertFalse(capturedTemp!!.exists())
    }

    @Test
    fun encryptionDoesNotSupplyCallerIvSoRandomizedAndroidKeystoreKeysSucceed() {
        val crypto = LocalFileCrypto(
            keyProvider = ::testKey,
            cipherFactory = { RandomizedEncryptionEnforcingCipher() },
        )
        val payload = ByteArray(130 * 1024 + 19) { i -> (i and 0xFF).toByte() }
        val file = tempFolder.newFile("keystore_sim.pdf")

        crypto.encryptingOutputStream(FileOutputStream(file)).use { out ->
            out.write(payload)
        }

        val decrypted = crypto.openPlaintextInputStream(file).use { it.readBytes() }
        assertArrayEquals(payload, decrypted)
    }

    /**
     * Simulates Android Keystore's `setRandomizedEncryptionRequired(true)` enforcement by
     * rejecting any caller-provided [AlgorithmParameterSpec] in `ENCRYPT_MODE`.
     */
    private class RandomizedEncryptionEnforcingCipher private constructor(
        spi: EnforcingCipherSpi,
    ) : Cipher(spi, spi.delegate.provider, "AES/GCM/NoPadding") {
        constructor() : this(EnforcingCipherSpi())

        private class EnforcingCipherSpi : CipherSpi() {
            val delegate: Cipher = getInstance("AES/GCM/NoPadding")

            override fun engineSetMode(mode: String?) = Unit
            override fun engineSetPadding(padding: String?) = Unit
            override fun engineGetBlockSize(): Int = delegate.blockSize
            override fun engineGetOutputSize(inputLen: Int): Int = delegate.getOutputSize(inputLen)
            override fun engineGetIV(): ByteArray? = delegate.iv
            override fun engineGetParameters(): AlgorithmParameters? = delegate.parameters

            override fun engineInit(opmode: Int, key: Key?, random: SecureRandom?) {
                delegate.init(opmode, key, random)
            }

            override fun engineInit(
                opmode: Int,
                key: Key?,
                params: AlgorithmParameterSpec?,
                random: SecureRandom?,
            ) {
                if (opmode == ENCRYPT_MODE && params != null) {
                    throw InvalidAlgorithmParameterException("Caller-provided IV not permitted")
                }
                delegate.init(opmode, key, params, random)
            }

            override fun engineInit(
                opmode: Int,
                key: Key?,
                params: AlgorithmParameters?,
                random: SecureRandom?,
            ) {
                if (opmode == ENCRYPT_MODE && params != null) {
                    throw InvalidAlgorithmParameterException("Caller-provided IV not permitted")
                }
                delegate.init(opmode, key, params, random)
            }

            override fun engineUpdate(input: ByteArray?, inputOffset: Int, inputLen: Int): ByteArray? =
                delegate.update(input, inputOffset, inputLen)

            override fun engineUpdate(
                input: ByteArray?,
                inputOffset: Int,
                inputLen: Int,
                output: ByteArray?,
                outputOffset: Int,
            ): Int = delegate.update(input, inputOffset, inputLen, output, outputOffset)

            override fun engineDoFinal(input: ByteArray?, inputOffset: Int, inputLen: Int): ByteArray =
                delegate.doFinal(input, inputOffset, inputLen)

            override fun engineDoFinal(
                input: ByteArray?,
                inputOffset: Int,
                inputLen: Int,
                output: ByteArray?,
                outputOffset: Int,
            ): Int = delegate.doFinal(input, inputOffset, inputLen, output, outputOffset)

            override fun engineUpdateAAD(src: ByteArray?, offset: Int, len: Int) {
                delegate.updateAAD(src, offset, len)
            }
        }
    }
}
