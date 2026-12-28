// Poké3DS - Built-in Universal 3DS Pokémon Save Editor
// Licensed under GPLv2 or any later version (see license.txt)
package com.poke3ds.editor.engine

class Gen7Save(
    override val data: ByteArray,
    override val format: SaveFormat
) : PokemonSave {

    companion object {
        const val SIZE_SM = 0x6BE00
        const val SIZE_USUM = 0x6CC00

        // Exact block tables verified against PKHeX.Core (offset, length)
        val BLOCKS_SM: List<Pair<Int, Int>> = listOf(
            0x00000 to 3552, 0x00E00 to 124, 0x01000 to 20, 0x01200 to 192, 0x01400 to 1564,
            0x01C00 to 3584, 0x02A00 to 3960, 0x03A00 to 552, 0x03E00 to 260, 0x04000 to 512,
            0x04200 to 32, 0x04400 to 4, 0x04600 to 88, 0x04800 to 1510, 0x04E00 to 222720,
            0x3B400 to 22316, 0x40C00 to 8, 0x40E00 to 4224, 0x42000 to 6664, 0x43C00 to 25608,
            0x4A200 to 25608, 0x50800 to 14744, 0x54200 to 256, 0x54400 to 256, 0x54600 to 66856,
            0x64C00 to 516, 0x65000 to 2912, 0x65C00 to 16208, 0x69C00 to 856, 0x6A000 to 1832,
            0x6A800 to 512, 0x6AA00 to 1816, 0x6B200 to 508, 0x6B400 to 512, 0x6B600 to 288,
            0x6B800 to 456, 0x6BA00 to 512
        )

        val BLOCKS_USUM: List<Pair<Int, Int>> = listOf(
            0x00000 to 3624, 0x01000 to 124, 0x01200 to 20, 0x01400 to 192, 0x01600 to 1564,
            0x01E00 to 3584, 0x02C00 to 3960, 0x03C00 to 552, 0x04000 to 780, 0x04400 to 508,
            0x04600 to 76, 0x04800 to 4, 0x04A00 to 88, 0x04C00 to 1510, 0x05200 to 222720,
            0x3B800 to 22316, 0x41000 to 8, 0x41200 to 4632, 0x42600 to 6664, 0x44200 to 25608,
            0x4A800 to 25608, 0x50E00 to 14744, 0x54800 to 256, 0x54A00 to 256, 0x54C00 to 66856,
            0x65200 to 516, 0x65600 to 2912, 0x66200 to 16208, 0x6A200 to 856, 0x6A600 to 1832,
            0x6AE00 to 512, 0x6B000 to 1816, 0x6B800 to 508, 0x6BA00 to 512, 0x6BC00 to 288,
            0x6BE00 to 456, 0x6C000 to 512, 0x6C200 to 924, 0x6C600 to 1024
        )
    }

    private val isUsum = format == SaveFormat.GEN7_USUM
    private val blocks = if (isUsum) BLOCKS_USUM else BLOCKS_SM
    private val tailOffset = data.size - 0x200
    private val memeBlockOffset = if (isUsum) 0x6C000 else 0x6BA00

    private val itemsBase = 0x00000
    private val statusOffset = if (isUsum) 0x01400 else 0x01200
    private val partyOffset = if (isUsum) 0x01600 else 0x01400
    private val partyCountOffset = partyOffset + 0x618
    private val zukanOffset = if (isUsum) 0x02C00 else 0x02A00
    private val miscOffset = if (isUsum) 0x04400 else 0x04000
    private val currentBoxOffset = if (isUsum) 0x051E3 else 0x04DE3
    private val boxOffset = if (isUsum) 0x05200 else 0x04E00
    private val playedOffset = if (isUsum) 0x41000 else 0x40C00

    override val boxCount: Int = 32
    override val boxSlotCount: Int = 30
    override val partyMaxSize: Int = 6
    override val generation: Int = 7
    override val supportsFullEditor: Boolean = true
    override val notes: String = "Full Gen 7 editor with authentic MemeCrypto signing (Party, 32 Boxes, Trainer, Bag, Z-Crystals, Hyper Training, unrestricted EVs/Stats/Abilities)."

    private data class PouchSpec(val name: String, val relOff: Int, val cap: Int, val maxCount: Int)
    private val pouchSpecs = if (isUsum) {
        listOf(
            PouchSpec("Items", 0x000, 427, 999),
            PouchSpec("Medicine", 0xB74, 60, 999),
            PouchSpec("TMs", 0x9C4, 108, 1),
            PouchSpec("Berries", 0xC64, 67, 999),
            PouchSpec("Key Items", 0x6AC, 198, 1),
            PouchSpec("Z-Crystals", 0xD70, 35, 1),
            PouchSpec("Rotom Powers", 0xDFC, 11, 999)
        )
    } else {
        listOf(
            PouchSpec("Items", 0x000, 430, 999),
            PouchSpec("Medicine", 0xB48, 64, 999),
            PouchSpec("TMs", 0x998, 108, 1),
            PouchSpec("Berries", 0xC48, 72, 999),
            PouchSpec("Key Items", 0x6B8, 184, 1),
            PouchSpec("Z-Crystals", 0xD68, 30, 1)
        )
    }

    override var trainer: TrainerData = readTrainer()
    override val pockets: List<BagPocket> = readPockets()

    private fun readTrainer(): TrainerData = TrainerData(
        name = PkxCrypto.readUtf16(data, statusOffset + 0x38, 12),
        tid = Checksums.readU16LE(data, statusOffset + 0),
        sid = Checksums.readU16LE(data, statusOffset + 2),
        gender = data[statusOffset + 5].toInt() and 0xFF,
        language = (data[statusOffset + 0x35].toInt() and 0xFF).coerceIn(1, 9),
        money = Checksums.readU32LE(data, miscOffset + 4).toInt(),
        bp = Checksums.readU16LE(data, miscOffset + 0x11C),
        badgesOrStamps = (Checksums.readU32LE(data, miscOffset + 8) ushr 4).toInt() and 0x7FFF,
        maxBadgesBits = 15,
        playedHours = Checksums.readU16LE(data, playedOffset),
        playedMinutes = data[playedOffset + 2].toInt() and 0xFF,
        playedSeconds = data[playedOffset + 3].toInt() and 0xFF,
        currentBox = (data[currentBoxOffset].toInt() and 0xFF).coerceIn(0, boxCount - 1)
    )

    private fun writeTrainer() {
        Checksums.writeU16LE(data, statusOffset + 0, trainer.tid and 0xFFFF)
        Checksums.writeU16LE(data, statusOffset + 2, trainer.sid and 0xFFFF)
        data[statusOffset + 5] = (trainer.gender and 1).toByte()
        data[statusOffset + 0x35] = trainer.language.coerceIn(1, 9).toByte()
        PkxCrypto.writeUtf16(data, statusOffset + 0x38, 12, trainer.name, 26)
        Checksums.writeU32LE(data, miscOffset + 4, trainer.money.coerceIn(0, 9_999_999).toLong())
        Checksums.writeU16LE(data, miscOffset + 0x11C, trainer.bp.coerceIn(0, 9999))
        val prevStampRaw = Checksums.readU32LE(data, miscOffset + 8) and 0xFFF8000FL
        val stampsShifted = (trainer.badgesOrStamps.toLong() and 0x7FFFL) shl 4
        Checksums.writeU32LE(data, miscOffset + 8, prevStampRaw or stampsShifted)
        Checksums.writeU16LE(data, playedOffset, trainer.playedHours.coerceIn(0, 999))
        data[playedOffset + 2] = trainer.playedMinutes.coerceIn(0, 59).toByte()
        data[playedOffset + 3] = trainer.playedSeconds.coerceIn(0, 59).toByte()
        data[currentBoxOffset] = trainer.currentBox.coerceIn(0, boxCount - 1).toByte()
    }

    private fun readPockets(): List<BagPocket> = pouchSpecs.map { spec ->
        val list = mutableListOf<BagItem>()
        val base = itemsBase + spec.relOff
        for (i in 0 until spec.cap) {
            val raw = Checksums.readU32LE(data, base + i * 4)
            val id = (raw and 0x3FFL).toInt()
            val cnt = ((raw ushr 10) and 0x3FFL).toInt()
            val isNew = ((raw ushr 20) and 1L) != 0L
            if (id > 0 && cnt > 0) {
                list.add(BagItem(id, cnt, isNew))
            }
        }
        BagPocket(spec.name, spec.cap, spec.maxCount, list)
    }

    private fun writePockets() {
        pouchSpecs.forEachIndexed { idx, spec ->
            val base = itemsBase + spec.relOff
            val items = pockets[idx].items
            for (i in 0 until spec.cap) {
                val it = items.getOrNull(i)
                val packed = if (it != null && it.itemId > 0 && it.count > 0) {
                    (it.itemId.toLong() and 0x3FFL) or
                        ((it.count.coerceIn(1, spec.maxCount).toLong() and 0x3FFL) shl 10) or
                        (if (it.isNew) 1L shl 20 else 0L)
                } else 0L
                Checksums.writeU32LE(data, base + i * 4, packed)
            }
        }
    }

    override val isChecksumValid: Boolean
        get() {
            // Verify every block CRC16Invert (with MemeCrypto region zeroed for block 36!)
            val copy = data.copyOf()
            copy.fill(0, memeBlockOffset + 0x100, memeBlockOffset + 0x180)
            val crcOk = blocks.indices.all { i ->
                val (off, len) = blocks[i]
                val stored = Checksums.readU16LE(data, tailOffset + 0x1A + i * 8)
                stored == Checksums.crc16Invert(copy, off, len)
            }
            return crcOk && MemeCrypto.verifySave(data)
        }

    override fun getParty(): List<PokemonEntry> {
        val count = (data[partyCountOffset].toInt() and 0xFF).coerceIn(0, 6)
        return (0 until 6).map { i ->
            val off = partyOffset + i * PkxCrypto.SIZE_PARTY
            val slice = data.copyOfRange(off, off + PkxCrypto.SIZE_PARTY)
            if (i >= count || PkxCrypto.isEmptySlot(slice)) {
                PokemonEntry(isEmpty = true, generation = 7)
            } else {
                PkxGen67Codec.decode(slice, isParty = true, gen = 7)
            }
        }
    }

    override fun setPartySlot(index: Int, entry: PokemonEntry) {
        require(index in 0 until 6)
        val off = partyOffset + index * PkxCrypto.SIZE_PARTY
        val enc = PkxGen67Codec.encode(entry, isParty = true)
        System.arraycopy(enc, 0, data, off, PkxCrypto.SIZE_PARTY)
        compactParty()
        val maxSp = if (isUsum) 807 else 802
        if (!entry.isEmpty && entry.species in 1..maxSp) {
            markPokedexCaught(entry.species)
        }
    }

    private fun compactParty() {
        val slots = mutableListOf<ByteArray>()
        for (i in 0 until 6) {
            val off = partyOffset + i * PkxCrypto.SIZE_PARTY
            val slice = data.copyOfRange(off, off + PkxCrypto.SIZE_PARTY)
            if (!PkxCrypto.isEmptySlot(slice)) slots.add(slice)
        }
        for (i in 0 until 6) {
            val off = partyOffset + i * PkxCrypto.SIZE_PARTY
            if (i < slots.size) {
                System.arraycopy(slots[i], 0, data, off, PkxCrypto.SIZE_PARTY)
            } else {
                val empty = PkxCrypto.emptySlotBytes(isParty = true)
                System.arraycopy(empty, 0, data, off, PkxCrypto.SIZE_PARTY)
            }
        }
        data[partyCountOffset] = slots.size.toByte()
    }

    override fun getBox(boxIndex: Int): List<PokemonEntry> {
        require(boxIndex in 0 until boxCount)
        return (0 until boxSlotCount).map { slot ->
            val off = boxOffset + (boxIndex * boxSlotCount + slot) * PkxCrypto.SIZE_STORED
            val slice = data.copyOfRange(off, off + PkxCrypto.SIZE_STORED)
            if (PkxCrypto.isEmptySlot(slice)) {
                PokemonEntry(isEmpty = true, generation = 7)
            } else {
                PkxGen67Codec.decode(slice, isParty = false, gen = 7)
            }
        }
    }

    override fun setBoxSlot(boxIndex: Int, slotIndex: Int, entry: PokemonEntry) {
        require(boxIndex in 0 until boxCount && slotIndex in 0 until boxSlotCount)
        val off = boxOffset + (boxIndex * boxSlotCount + slotIndex) * PkxCrypto.SIZE_STORED
        val enc = PkxGen67Codec.encode(entry, isParty = false)
        System.arraycopy(enc, 0, data, off, PkxCrypto.SIZE_STORED)
        val maxSp = if (isUsum) 807 else 802
        if (!entry.isEmpty && entry.species in 1..maxSp) {
            markPokedexCaught(entry.species)
        }
    }

    private fun markPokedexCaught(species: Int) {
        val bit = species - 1
        val byteIdx = bit / 8
        val mask = 1 shl (bit % 8)
        // Caught flag @ Zukan + 0x88, Seen flag @ Zukan + 0xF0
        data[zukanOffset + 0x88 + byteIdx] = (data[zukanOffset + 0x88 + byteIdx].toInt() or mask).toByte()
        data[zukanOffset + 0xF0 + byteIdx] = (data[zukanOffset + 0xF0 + byteIdx].toInt() or mask).toByte()
    }

    override fun unlockAllPokedex() {
        val maxSp = if (isUsum) 807 else 802
        for (sp in 1..maxSp) {
            markPokedexCaught(sp)
        }
    }

    override fun exportPokemonBytes(entry: PokemonEntry, isParty: Boolean): ByteArray =
        PkxGen67Codec.encode(entry, isParty)

    override fun importPokemonBytes(raw: ByteArray): PokemonEntry =
        PkxGen67Codec.decode(raw, isParty = raw.size >= PkxCrypto.SIZE_PARTY, gen = 7)

    override fun recalculateChecksums() {
        // 1. Zero out MemeCrypto signature region before hashing Block 36!
        data.fill(0, memeBlockOffset + 0x100, memeBlockOffset + 0x180)
        // 2. Recompute all 37 (SM) / 39 (USUM) CRC16Invert checksums
        blocks.forEachIndexed { i, (off, len) ->
            val crc = Checksums.crc16Invert(data, off, len)
            Checksums.writeU16LE(data, tailOffset + 0x1A + i * 8, crc)
        }
        // 3. Re-sign the checksum table using Game Freak's MemeCrypto key!
        MemeCrypto.signSaveInPlace(data)
    }

    private fun sanitizeEmptyPartySlots() {
        for (i in 0 until 6) {
            val off = partyOffset + i * PkxCrypto.SIZE_PARTY
            val slice = data.copyOfRange(off, off + PkxCrypto.SIZE_PARTY)
            if (PkxCrypto.isEmptySlot(slice)) {
                val empty = PkxCrypto.emptySlotBytes(isParty = true)
                System.arraycopy(empty, 0, data, off, PkxCrypto.SIZE_PARTY)
            }
        }
    }

    override fun toFinalBytes(): ByteArray {
        sanitizeEmptyPartySlots()
        writeTrainer()
        writePockets()
        recalculateChecksums()
        return data.copyOf()
    }
}
