// Poké3DS - Built-in Universal 3DS Pokémon Save Editor
// Gen 7 SM/USUM save file MemeCrypto signing/verification routine.
// Reference algorithm from PKHeX.Core (GPLv3) / FlagBrew memecrypto.
package com.poke3ds.editor.engine

import java.math.BigInteger
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

object MemeCrypto {
    const val SIZE_G7SM = 0x6BE00
    const val SIZE_G7USUM = 0x6CC00
    private const val SIG_OFFSET_IN_BLOCK = 0x100
    private const val SIG_TOTAL_LEN = 0x80
    private const val RSA_SIG_LEN = 0x60
    private const val CHUNK = 0x10

    // PokedexAndSaveFile (key index 3) DER public key
    private val DER_3: ByteArray = intArrayOf(
        0x30, 0x7C, 0x30, 0x0D, 0x06, 0x09, 0x2A, 0x86, 0x48, 0x86, 0xF7, 0x0D, 0x01, 0x01, 0x01, 0x05,
        0x00, 0x03, 0x6B, 0x00, 0x30, 0x68, 0x02, 0x61, 0x00, 0xB6, 0x1E, 0x19, 0x20, 0x91, 0xF9, 0x0A,
        0x8F, 0x76, 0xA6, 0xEA, 0xAA, 0x9A, 0x3C, 0xE5, 0x8C, 0x86, 0x3F, 0x39, 0xAE, 0x25, 0x3F, 0x03,
        0x78, 0x16, 0xF5, 0x97, 0x58, 0x54, 0xE0, 0x7A, 0x9A, 0x45, 0x66, 0x01, 0xE7, 0xC9, 0x4C, 0x29,
        0x75, 0x9F, 0xE1, 0x55, 0xC0, 0x64, 0xED, 0xDF, 0xA1, 0x11, 0x44, 0x3F, 0x81, 0xEF, 0x1A, 0x42,
        0x8C, 0xF6, 0xCD, 0x32, 0xF9, 0xDA, 0xC9, 0xD4, 0x8E, 0x94, 0xCF, 0xB3, 0xF6, 0x90, 0x12, 0x0E,
        0x8E, 0x6B, 0x91, 0x11, 0xAD, 0xDA, 0xF1, 0x1E, 0x7C, 0x96, 0x20, 0x8C, 0x37, 0xC0, 0x14, 0x3F,
        0xF2, 0xBF, 0x3D, 0x7E, 0x83, 0x11, 0x41, 0xA9, 0x73, 0x02, 0x03, 0x01, 0x00, 0x01
    ).map { it.toByte() }.toByteArray()

    // PokedexAndSaveFile (key index 3) private exponent D
    private val D_3: ByteArray = intArrayOf(
        0x00, 0x77, 0x54, 0x55, 0x66, 0x8F, 0xFF, 0x3C, 0xBA, 0x30, 0x26, 0xC2, 0xD0, 0xB2, 0x6B, 0x80,
        0x85, 0x89, 0x59, 0x58, 0x34, 0x11, 0x57, 0xAE, 0xB0, 0x3B, 0x6B, 0x04, 0x95, 0xEE, 0x57, 0x80,
        0x3E, 0x21, 0x86, 0xEB, 0x6C, 0xB2, 0xEB, 0x62, 0xA7, 0x1D, 0xF1, 0x8A, 0x3C, 0x9C, 0x65, 0x79,
        0x07, 0x76, 0x70, 0x96, 0x1B, 0x3A, 0x61, 0x02, 0xDA, 0xBE, 0x5A, 0x19, 0x4A, 0xB5, 0x8C, 0x32,
        0x50, 0xAE, 0xD5, 0x97, 0xFC, 0x78, 0x97, 0x8A, 0x32, 0x6D, 0xB1, 0xD7, 0xB2, 0x8D, 0xCC, 0xCB,
        0x2A, 0x3E, 0x01, 0x4E, 0xDB, 0xD3, 0x97, 0xAD, 0x33, 0xB8, 0xF2, 0x8C, 0xD5, 0x25, 0x05, 0x42,
        0x51
    ).map { it.toByte() }.toByteArray()

    private val modulusN: BigInteger = BigInteger(1, DER_3.copyOfRange(0x18, 0x18 + 0x61))
    private val exponentE: BigInteger = BigInteger(1, DER_3.copyOfRange(0x7B, 0x7B + 0x03))
    private val exponentD: BigInteger = BigInteger(1, D_3)

    /**
     * Resigns a Gen 7 Sun/Moon (0x6BE00) or Ultra Sun/Ultra Moon (0x6CC00) save file in place.
     * Block 36 checksums MUST already be updated? Actually the checksum table covers blocks 0..36/38,
     * and the MemeCrypto signature sits inside Block 36 at +0x100..+0x180 which MUST be zeroed when
     * computing Block 36's CRC-16? Wait — PKHeX zeroes Block 36 +0x100..+0x180 before CRC, computes
     * all block CRCs, then writes MemeCrypto signature over the checksum table!
     */
    fun signSaveInPlace(save: ByteArray) {
        val isUsum = save.size == SIZE_G7USUM
        require(save.size == SIZE_G7SM || isUsum) {
            "Unsupported Gen 7 save size: 0x${save.size.toString(16)}"
        }
        val chkTableOffset = save.size - 0x200
        val chkSigLength = if (isUsum) 0x150 else 0x140
        val memeOffset = (if (isUsum) 0x6C000 else 0x6BA00) + SIG_OFFSET_IN_BLOCK

        val sigBuf = ByteArray(SIG_TOTAL_LEN)
        val sha256 = MessageDigest.getInstance("SHA-256")
        sha256.update(save, chkTableOffset, chkSigLength)
        val digest = sha256.digest()
        System.arraycopy(digest, 0, sigBuf, 0, 0x20)

        signMemeDataInPlace(sigBuf)
        System.arraycopy(sigBuf, 0, save, memeOffset, SIG_TOTAL_LEN)
    }

    fun verifySave(save: ByteArray): Boolean {
        val isUsum = save.size == SIZE_G7USUM
        if (save.size != SIZE_G7SM && !isUsum) return false
        val chkTableOffset = save.size - 0x200
        val chkSigLength = if (isUsum) 0x150 else 0x140
        val memeOffset = (if (isUsum) 0x6C000 else 0x6BA00) + SIG_OFFSET_IN_BLOCK

        val expectedSha256 = MessageDigest.getInstance("SHA-256").apply {
            update(save, chkTableOffset, chkSigLength)
        }.digest()
        val stored = save.copyOfRange(memeOffset, memeOffset + SIG_TOTAL_LEN)
        val rsaIn = stored.copyOfRange(SIG_TOTAL_LEN - RSA_SIG_LEN, SIG_TOTAL_LEN)
        val rsaOut = modPowToFixed(rsaIn, exponentE, RSA_SIG_LEN)

        if (decryptAndCompare(stored, rsaOut, expectedSha256)) return true
        rsaOut[0] = (rsaOut[0].toInt() or 0x80).toByte()
        return decryptAndCompare(stored, rsaOut, expectedSha256)
    }

    private fun decryptAndCompare(orig: ByteArray, rsaDec: ByteArray, expectedSha256: ByteArray): Boolean {
        val buf = orig.copyOf()
        System.arraycopy(rsaDec, 0, buf, SIG_TOTAL_LEN - RSA_SIG_LEN, RSA_SIG_LEN)
        val payload = buf.copyOfRange(0, SIG_TOTAL_LEN - RSA_SIG_LEN)
        val sig = buf.copyOfRange(SIG_TOTAL_LEN - RSA_SIG_LEN, SIG_TOTAL_LEN)
        aesDecrypt(payload, sig)
        System.arraycopy(sig, 0, buf, SIG_TOTAL_LEN - RSA_SIG_LEN, RSA_SIG_LEN)
        val sha1 = MessageDigest.getInstance("SHA-1").apply {
            update(buf, 0, SIG_TOTAL_LEN - 8)
        }.digest()
        for (i in 0 until 8) {
            if (sha1[i] != buf[SIG_TOTAL_LEN - 8 + i]) return false
        }
        for (i in 0 until 0x20) {
            if (buf[i] != expectedSha256[i]) return false
        }
        return true
    }

    private fun signMemeDataInPlace(data: ByteArray) {
        val sha1 = MessageDigest.getInstance("SHA-1")
        sha1.update(data, 0, data.size - 8)
        val h = sha1.digest()
        System.arraycopy(h, 0, data, data.size - 8, 8)

        val payloadLen = data.size - RSA_SIG_LEN
        val payload = data.copyOfRange(0, payloadLen)
        val sig = data.copyOfRange(payloadLen, data.size)

        aesEncrypt(payload, sig)
        sig[0] = (sig[0].toInt() and 0x7F).toByte()
        val signed = modPowToFixed(sig, exponentD, RSA_SIG_LEN)
        System.arraycopy(signed, 0, data, payloadLen, RSA_SIG_LEN)
    }

    private fun getAesCipher(payload: ByteArray, mode: Int): Cipher {
        val sha1 = MessageDigest.getInstance("SHA-1")
        sha1.update(DER_3)
        sha1.update(payload)
        val key = sha1.digest().copyOfRange(0, CHUNK)
        return Cipher.getInstance("AES/ECB/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"))
        }
    }

    private fun aesEncrypt(payload: ByteArray, sig: ByteArray) {
        val cipher = getAesCipher(payload, Cipher.ENCRYPT_MODE)
        val temp = ByteArray(CHUNK)
        val nextXor = ByteArray(CHUNK)

        var i = 0
        while (i < sig.size) {
            xorInPlace(sig, i, temp)
            val enc = cipher.doFinal(sig, i, CHUNK)
            System.arraycopy(enc, 0, sig, i, CHUNK)
            System.arraycopy(enc, 0, temp, 0, CHUNK)
            i += CHUNK
        }
        xorInto(temp, sig, 0)
        getSubKey(temp, nextXor)
        i = 0
        while (i < sig.size) {
            xorInPlace(sig, i, nextXor)
            i += CHUNK
        }
        temp.fill(0)
        i = sig.size - CHUNK
        while (i >= 0) {
            System.arraycopy(sig, i, nextXor, 0, CHUNK)
            val enc = cipher.doFinal(sig, i, CHUNK)
            System.arraycopy(enc, 0, sig, i, CHUNK)
            xorInPlace(sig, i, temp)
            System.arraycopy(nextXor, 0, temp, 0, CHUNK)
            i -= CHUNK
        }
    }

    private fun aesDecrypt(payload: ByteArray, sig: ByteArray) {
        val cipher = getAesCipher(payload, Cipher.DECRYPT_MODE)
        val temp = ByteArray(CHUNK)
        val nextXor = ByteArray(CHUNK)

        var i = sig.size - CHUNK
        while (i >= 0) {
            xorInto(temp, sig, i)
            val dec = cipher.doFinal(temp)
            System.arraycopy(dec, 0, temp, 0, CHUNK)
            System.arraycopy(dec, 0, sig, i, CHUNK)
            i -= CHUNK
        }
        xorInto(temp, sig, sig.size - CHUNK)
        getSubKey(temp, nextXor)
        i = 0
        while (i < sig.size) {
            xorInPlace(sig, i, nextXor)
            i += CHUNK
        }
        nextXor.fill(0)
        i = 0
        while (i < sig.size) {
            System.arraycopy(sig, i, temp, 0, CHUNK)
            val dec = cipher.doFinal(sig, i, CHUNK)
            System.arraycopy(dec, 0, sig, i, CHUNK)
            xorInPlace(sig, i, nextXor)
            System.arraycopy(temp, 0, nextXor, 0, CHUNK)
            i += CHUNK
        }
    }

    private fun getSubKey(temp: ByteArray, subkey: ByteArray) {
        var i = 0
        while (i < temp.size) {
            val b1 = temp[i].toInt() and 0xFF
            val b2 = temp[i + 1].toInt() and 0xFF
            subkey[i] = ((2 * b1) + (b2 ushr 7)).toByte()
            var v2 = (2 * b2) and 0xFF
            if (i + 2 < temp.size) {
                val b3 = temp[i + 2].toInt() and 0xFF
                v2 = (v2 + (b3 ushr 7)) and 0xFF
            }
            subkey[i + 1] = v2.toByte()
            i += 2
        }
        if ((temp[0].toInt() and 0x80) != 0) {
            subkey[0xF] = (subkey[0xF].toInt() xor 0x87).toByte()
        }
    }

    private fun xorInPlace(target: ByteArray, offset: Int, mask: ByteArray) {
        for (j in mask.indices) {
            target[offset + j] = (target[offset + j].toInt() xor mask[j].toInt()).toByte()
        }
    }

    private fun xorInto(target: ByteArray, src: ByteArray, srcOffset: Int) {
        for (j in target.indices) {
            target[j] = (target[j].toInt() xor src[srcOffset + j].toInt()).toByte()
        }
    }

    private fun modPowToFixed(input: ByteArray, exp: BigInteger, outLen: Int): ByteArray {
        val m = BigInteger(1, input)
        val raw = m.modPow(exp, modulusN).toByteArray()
        val out = ByteArray(outLen)
        val srcOffset = if (raw.size > outLen) raw.size - outLen else 0
        val copyLen = minOf(raw.size, outLen)
        val dstOffset = outLen - copyLen
        System.arraycopy(raw, srcOffset, out, dstOffset, copyLen)
        return out
    }
}
