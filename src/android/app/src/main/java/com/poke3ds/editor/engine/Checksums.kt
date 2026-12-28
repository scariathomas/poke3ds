// Poké3DS - Built-in Universal 3DS Pokémon Save Editor
// Licensed under GPLv2 or any later version (see license.txt)
package com.poke3ds.editor.engine

object Checksums {
    /**
     * Gen 6 (X/Y/OR/AS) block checksum: CRC-16/CCITT-FALSE (poly 0x1021, init 0xFFFF).
     */
    fun crc16CcittFalse(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): Int {
        var crc = 0xFFFF
        val end = offset + length
        for (i in offset until end) {
            crc = crc xor ((data[i].toInt() and 0xFF) shl 8)
            for (b in 0 until 8) {
                crc = if ((crc and 0x8000) != 0) {
                    ((crc shl 1) xor 0x1021) and 0xFFFF
                } else {
                    (crc shl 1) and 0xFFFF
                }
            }
        }
        return crc and 0xFFFF
    }

    /**
     * Gen 7 (SM/USUM) block checksum: Checksums.CRC16Invert (poly 0xA001 reflected, init 0xFFFF, xorout 0xFFFF).
     */
    fun crc16Invert(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): Int {
        var crc = 0xFFFF
        val end = offset + length
        for (i in offset until end) {
            crc = crc xor (data[i].toInt() and 0xFF)
            for (b in 0 until 8) {
                crc = if ((crc and 1) != 0) {
                    (crc ushr 1) xor 0xA001
                } else {
                    crc ushr 1
                }
            }
        }
        return crc.inv() and 0xFFFF
    }

    /**
     * Gen 1 (Red/Blue/Yellow/Green) 8-bit complement checksum.
     */
    fun gen1Checksum(data: ByteArray, start: Int, endExclusive: Int): Int {
        var sum = 0
        for (i in start until endExclusive) {
            sum = (sum + (data[i].toInt() and 0xFF)) and 0xFF
        }
        return sum.inv() and 0xFF
    }

    /**
     * Gen 2 (Gold/Silver/Crystal) 16-bit additive checksum.
     */
    fun gen2Checksum(data: ByteArray, start: Int, endInclusive: Int): Int {
        var sum = 0
        for (i in start..endInclusive) {
            sum = (sum + (data[i].toInt() and 0xFF)) and 0xFFFF
        }
        return sum and 0xFFFF
    }

    /**
     * PK6/PK7 checksum: 16-bit sum of little-endian u16 words in decrypted range [0x08, 0xE8).
     */
    fun pkxChecksum(decrypted: ByteArray): Int {
        var sum = 0
        var i = 0x08
        while (i < 0xE8) {
            val lo = decrypted[i].toInt() and 0xFF
            val hi = decrypted[i + 1].toInt() and 0xFF
            sum = (sum + (lo or (hi shl 8))) and 0xFFFF
            i += 2
        }
        return sum and 0xFFFF
    }

    fun readU16LE(data: ByteArray, offset: Int): Int =
        (data[offset].toInt() and 0xFF) or ((data[offset + 1].toInt() and 0xFF) shl 8)

    fun writeU16LE(data: ByteArray, offset: Int, value: Int) {
        data[offset] = (value and 0xFF).toByte()
        data[offset + 1] = ((value ushr 8) and 0xFF).toByte()
    }

    fun readU16BE(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)

    fun writeU16BE(data: ByteArray, offset: Int, value: Int) {
        data[offset] = ((value ushr 8) and 0xFF).toByte()
        data[offset + 1] = (value and 0xFF).toByte()
    }

    fun readU32LE(data: ByteArray, offset: Int): Long =
        (data[offset].toLong() and 0xFFL) or
            ((data[offset + 1].toLong() and 0xFFL) shl 8) or
            ((data[offset + 2].toLong() and 0xFFL) shl 16) or
            ((data[offset + 3].toLong() and 0xFFL) shl 24)

    fun writeU32LE(data: ByteArray, offset: Int, value: Long) {
        data[offset] = (value and 0xFFL).toByte()
        data[offset + 1] = ((value ushr 8) and 0xFFL).toByte()
        data[offset + 2] = ((value ushr 16) and 0xFFL).toByte()
        data[offset + 3] = ((value ushr 24) and 0xFFL).toByte()
    }

    fun readU24BE(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 16) or
            ((data[offset + 1].toInt() and 0xFF) shl 8) or
            (data[offset + 2].toInt() and 0xFF)

    fun writeU24BE(data: ByteArray, offset: Int, value: Int) {
        data[offset] = ((value ushr 16) and 0xFF).toByte()
        data[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        data[offset + 2] = (value and 0xFF).toByte()
    }
}
