// Poké3DS - Built-in Universal 3DS Pokémon Save Editor
// Licensed under GPLv2 or any later version (see license.txt)
package com.poke3ds.editor.engine

import java.nio.ByteBuffer
import java.nio.ByteOrder

object PkxCrypto {
    const val SIZE_STORED = 232
    const val SIZE_PARTY = 260
    const val BLOCK_SIZE = 56

    // Exact Gen 6/7 24 block-order permutations (A=0, B=1, C=2, D=3)
    private val BLOCK_POS: Array<IntArray> = arrayOf(
        intArrayOf(0, 1, 2, 3), intArrayOf(0, 1, 3, 2), intArrayOf(0, 2, 1, 3), intArrayOf(0, 3, 1, 2),
        intArrayOf(0, 2, 3, 1), intArrayOf(0, 3, 2, 1), intArrayOf(1, 0, 2, 3), intArrayOf(1, 0, 3, 2),
        intArrayOf(2, 0, 1, 3), intArrayOf(3, 0, 1, 2), intArrayOf(2, 0, 3, 1), intArrayOf(3, 0, 2, 1),
        intArrayOf(1, 2, 0, 3), intArrayOf(1, 3, 0, 2), intArrayOf(2, 1, 0, 3), intArrayOf(3, 1, 0, 2),
        intArrayOf(2, 3, 0, 1), intArrayOf(3, 2, 0, 1), intArrayOf(1, 2, 3, 0), intArrayOf(1, 3, 2, 0),
        intArrayOf(2, 1, 3, 0), intArrayOf(3, 1, 2, 0), intArrayOf(2, 3, 1, 0), intArrayOf(3, 2, 1, 0),
    )

    private fun lcgNext(seed: Long): Long =
        (seed * 0x41C64E6DL + 0x00006073L) and 0xFFFFFFFFL

    private fun cryptBytes(data: ByteArray, start: Int, end: Int, seedInit: Long) {
        var seed = seedInit and 0xFFFFFFFFL
        var i = start
        while (i < end) {
            seed = lcgNext(seed)
            val key = ((seed ushr 16) and 0xFFFFL).toInt()
            val cur = Checksums.readU16LE(data, i)
            Checksums.writeU16LE(data, i, cur xor key)
            i += 2
        }
    }

    private val EMPTY_STORED: ByteArray by lazy { encryptRaw(ByteArray(SIZE_STORED), isParty = false) }
    private val EMPTY_PARTY: ByteArray by lazy { encryptRaw(ByteArray(SIZE_PARTY), isParty = true) }

    /**
     * Exact Gen 6/7 encrypted empty slot bytes (all-zero decrypted PK6/PK7 encrypted with EC=0).
     * Writing raw 0x00 bytes instead decrypts with LCG(0) to checksum 0x4D61 != 0x0000 (Bad Egg!).
     */
    fun emptySlotBytes(isParty: Boolean): ByteArray =
        (if (isParty) EMPTY_PARTY else EMPTY_STORED).copyOf()

    private fun encryptRaw(decrypted: ByteArray, isParty: Boolean): ByteArray {
        val size = if (isParty) SIZE_PARTY else SIZE_STORED
        val buf = decrypted.copyOf(size)
        cryptBytes(buf, 0x08, SIZE_STORED, 0L)
        if (isParty) {
            cryptBytes(buf, SIZE_STORED, SIZE_PARTY, 0L)
        }
        return buf
    }

    fun isEmptySlot(encrypted: ByteArray, offset: Int = 0): Boolean {
        val ec = Checksums.readU32LE(encrypted, offset)
        val sanity = Checksums.readU16LE(encrypted, offset + 4)
        val chk = Checksums.readU16LE(encrypted, offset + 6)
        if (ec == 0L && sanity == 0) {
            if (chk == 0) return true
            // Some retail Gen 6/7 empty slots have a non-zero dummy checksum (e.g. 0x0545) with Species=0.
            // With EC=0, the first LCG step yields key=0, so bytes [0x08, 0x0A) are already decrypted species.
            val species = Checksums.readU16LE(encrypted, offset + 8)
            if (species == 0) return true
        }
        return false
    }

    fun decrypt(encrypted: ByteArray, isParty: Boolean): ByteArray {
        val size = if (isParty) SIZE_PARTY else SIZE_STORED
        val buf = encrypted.copyOf(size)
        val ec = Checksums.readU32LE(buf, 0)
        val pidChk = Checksums.readU16LE(buf, 6).toLong()

        // 1. Decrypt main blocks [0x08, 0xE8) using EC
        cryptBytes(buf, 0x08, SIZE_STORED, ec)
        // 2. Decrypt party stats [0xE8, 0x104) using EC (same seed!)
        if (isParty) {
            cryptBytes(buf, SIZE_STORED, SIZE_PARTY, ec)
        }
        // 3. Unshuffle 4 blocks A/B/C/D
        val sv = ((ec ushr 13) and 0x1FL).toInt() % 24
        val order = BLOCK_POS[sv]
        val unshuffled = buf.copyOf()
        for (blockIdx in 0 until 4) {
            val srcPos = 8 + order[blockIdx] * BLOCK_SIZE
            val dstPos = 8 + blockIdx * BLOCK_SIZE
            System.arraycopy(buf, srcPos, unshuffled, dstPos, BLOCK_SIZE)
        }
        // Preserve checksum field
        Checksums.writeU16LE(unshuffled, 6, pidChk.toInt())
        return unshuffled
    }

    fun encrypt(decrypted: ByteArray, isParty: Boolean): ByteArray {
        val size = if (isParty) SIZE_PARTY else SIZE_STORED
        val buf = decrypted.copyOf(size)
        // Recompute PKX checksum over decrypted blocks [0x08, 0xE8)
        val chk = Checksums.pkxChecksum(buf)
        Checksums.writeU16LE(buf, 6, chk)

        val ec = Checksums.readU32LE(buf, 0)
        val sv = ((ec ushr 13) and 0x1FL).toInt() % 24
        val order = BLOCK_POS[sv]

        // 1. Shuffle blocks
        val shuffled = buf.copyOf()
        for (blockIdx in 0 until 4) {
            val srcPos = 8 + blockIdx * BLOCK_SIZE
            val dstPos = 8 + order[blockIdx] * BLOCK_SIZE
            System.arraycopy(buf, srcPos, shuffled, dstPos, BLOCK_SIZE)
        }
        // 2. Encrypt main blocks [0x08, 0xE8)
        cryptBytes(shuffled, 0x08, SIZE_STORED, ec)
        // 3. Encrypt party stats [0xE8, 0x104)
        if (isParty) {
            cryptBytes(shuffled, SIZE_STORED, SIZE_PARTY, ec)
        }
        return shuffled
    }

    fun readUtf16(data: ByteArray, offset: Int, maxChars: Int): String {
        val sb = StringBuilder()
        for (i in 0 until maxChars) {
            val ch = Checksums.readU16LE(data, offset + i * 2)
            if (ch == 0) break
            sb.append(ch.toChar())
        }
        return sb.toString()
    }

    fun writeUtf16(data: ByteArray, offset: Int, maxChars: Int, text: String, byteLen: Int = (maxChars + 1) * 2) {
        // Clear target region with 0x0000
        for (i in 0 until byteLen) {
            if (offset + i < data.size) data[offset + i] = 0
        }
        val count = minOf(text.length, maxChars)
        for (i in 0 until count) {
            Checksums.writeU16LE(data, offset + i * 2, text[i].code)
        }
    }

    fun isShiny(tid: Int, sid: Int, pid: Long): Boolean {
        val pHigh = ((pid ushr 16) and 0xFFFFL).toInt()
        val pLow = (pid and 0xFFFFL).toInt()
        return ((tid xor sid xor pHigh xor pLow) and 0xFFFF) < 16
    }

    fun makeShinyPid(tid: Int, sid: Int, pid: Long): Long {
        val pHigh = ((pid ushr 16) and 0xFFFFL).toInt()
        val pLow = (tid xor sid xor pHigh) and 0xFFFF
        return ((pHigh.toLong() shl 16) or pLow.toLong()) and 0xFFFFFFFFL
    }

    fun makeNonShinyPid(tid: Int, sid: Int, pid: Long): Long {
        if (!isShiny(tid, sid, pid)) return pid
        val pHigh = ((pid ushr 16) and 0xFFFFL).toInt()
        val pLow = (pid.toInt() xor 0x1000) and 0xFFFF
        return ((pHigh.toLong() shl 16) or pLow.toLong()) and 0xFFFFFFFFL
    }

    // === Gen 1 & Gen 2 International Text Charset ===
    private val G12_MAP: Map<Int, Char> = buildMap {
        put(0x7F, ' ')
        for (i in 0 until 26) put(0x80 + i, ('A' + i))
        for (i in 0 until 26) put(0xA0 + i, ('a' + i))
        for (i in 0 until 10) put(0xF6 + i, ('0' + i))
        put(0xE0, '\''); put(0xE1, 'P'); put(0xE2, 'M')
        put(0xE3, '-'); put(0xE6, '?'); put(0xE7, '!')
        put(0xE8, '.'); put(0xEF, '♂'); put(0xF1, '×')
        put(0xF2, '.'); put(0xF3, '/'); put(0xF4, ',')
        put(0xF5, '♀')
        put(0x9C, ':'); put(0x9A, '('); put(0x9B, ')')
        put(0x9D, ';'); put(0x9E, '['); put(0x9F, ']')
    }
    private val G12_REV: Map<Char, Int> = buildMap {
        put(' ', 0x7F)
        for (i in 0 until 26) put('A' + i, 0x80 + i)
        for (i in 0 until 26) put('a' + i, 0xA0 + i)
        for (i in 0 until 10) put('0' + i, 0xF6 + i)
        put('\'', 0xE0); put('-', 0xE3); put('?', 0xE6); put('!', 0xE7)
        put('.', 0xE8); put('♂', 0xEF); put('♀', 0xF5)
        put('/', 0xF3); put(',', 0xF4)
        put(':', 0x9C); put('(', 0x9A); put(')', 0x9B)
        put(';', 0x9D); put('[', 0x9E); put(']', 0x9F)
    }

    fun readGen12String(data: ByteArray, offset: Int, len: Int): String {
        val sb = StringBuilder()
        for (i in 0 until len) {
            val b = data[offset + i].toInt() and 0xFF
            if (b == 0x50 || b == 0x00) break
            sb.append(G12_MAP[b] ?: '?')
        }
        return sb.toString()
    }

    fun writeGen12String(data: ByteArray, offset: Int, len: Int, text: String, maxChars: Int = len - 1) {
        for (i in 0 until len) data[offset + i] = 0x50.toByte()
        val count = minOf(text.length, maxChars)
        for (i in 0 until count) {
            val code = G12_REV[text[i]] ?: G12_REV[text[i].uppercaseChar()] ?: 0x7F
            data[offset + i] = code.toByte()
        }
    }

    fun readBcd(data: ByteArray, offset: Int, len: Int): Int {
        var value = 0
        for (i in 0 until len) {
            val b = data[offset + i].toInt() and 0xFF
            value = value * 100 + ((b ushr 4) * 10) + (b and 0x0F)
        }
        return value
    }

    fun writeBcd(data: ByteArray, offset: Int, len: Int, value: Int) {
        var v = value.coerceAtLeast(0)
        for (i in len - 1 downTo 0) {
            val lo = v % 10; v /= 10
            val hi = v % 10; v /= 10
            data[offset + i] = ((hi shl 4) or lo).toByte()
        }
    }
}
