// Poké3DS - Built-in Universal 3DS Pokémon Save Editor
// Licensed under GPLv2 or any later version (see license.txt)
package com.poke3ds.editor.engine

class Gen6Save(
    override val data: ByteArray,
    override val format: SaveFormat
) : PokemonSave {

    companion object {
        const val SIZE_XY = 0x65600
        const val SIZE_ORAS = 0x76000

        // Exact block tables verified against PKHeX.Core (id, offset, length)
        val BLOCKS_XY: List<Pair<Int, Int>> = listOf(
            0x00000 to 712, 0x00400 to 2952, 0x01000 to 44, 0x01200 to 56, 0x01400 to 336,
            0x01600 to 4, 0x01800 to 8, 0x01A00 to 448, 0x01C00 to 190, 0x01E00 to 36,
            0x02000 to 8448, 0x04200 to 320, 0x04400 to 1088, 0x04A00 to 1396, 0x05000 to 20008,
            0x0A000 to 20008, 0x0F000 to 20008, 0x14000 to 368, 0x14200 to 1564, 0x14A00 to 1284,
            0x15000 to 1696, 0x15800 to 1604, 0x16000 to 260, 0x16200 to 4, 0x16400 to 1056,
            0x16A00 to 100, 0x16C00 to 1008, 0x17000 to 1804, 0x17800 to 384, 0x17A00 to 4,
            0x17C00 to 12, 0x17E00 to 72, 0x18000 to 84, 0x18200 to 1604, 0x18A00 to 1480,
            0x19000 to 760, 0x19400 to 6976, 0x1B000 to 500, 0x1B200 to 496, 0x1B400 to 534,
            0x1B800 to 912, 0x1BC00 to 6800, 0x1D800 to 776, 0x1DC00 to 1560, 0x1E400 to 604,
            0x1E800 to 2100, 0x1F200 to 792, 0x1F600 to 2000, 0x1FE00 to 3144, 0x20C00 to 120,
            0x20E00 to 512, 0x21000 to 3204, 0x21E00 to 1576, 0x22600 to 215760, 0x57200 to 57432
        )

        val BLOCKS_ORAS: List<Pair<Int, Int>> = listOf(
            0x00000 to 712, 0x00400 to 2960, 0x01000 to 44, 0x01200 to 56, 0x01400 to 336,
            0x01600 to 4, 0x01800 to 8, 0x01A00 to 448, 0x01C00 to 190, 0x01E00 to 36,
            0x02000 to 8448, 0x04200 to 304, 0x04400 to 1088, 0x04A00 to 1396, 0x05000 to 20008,
            0x0A000 to 20008, 0x0F000 to 20008, 0x14000 to 368, 0x14200 to 1564, 0x14A00 to 1284,
            0x15000 to 4556, 0x16200 to 1604, 0x16A00 to 260, 0x16C00 to 4, 0x16E00 to 1056,
            0x17400 to 100, 0x17600 to 1008, 0x17A00 to 1804, 0x18200 to 384, 0x18400 to 4,
            0x18600 to 12, 0x18800 to 72, 0x18A00 to 84, 0x18C00 to 1604, 0x19400 to 1480,
            0x19A00 to 760, 0x19E00 to 6976, 0x1BA00 to 500, 0x1BC00 to 992, 0x1C000 to 534,
            0x1C400 to 1600, 0x1CC00 to 6800, 0x1E800 to 1024, 0x1EC00 to 1560, 0x1F400 to 604,
            0x1F800 to 2100, 0x20200 to 792, 0x20600 to 2000, 0x20E00 to 3144, 0x21C00 to 120,
            0x21E00 to 512, 0x22000 to 3204, 0x22E00 to 1576, 0x23600 to 1024, 0x23A00 to 31440,
            0x2B600 to 30896, 0x33000 to 215760, 0x67C00 to 57432
        )
    }

    private val isOras = format == SaveFormat.GEN6_ORAS
    private val blocks = if (isOras) BLOCKS_ORAS else BLOCKS_XY
    private val tailOffset = data.size - 0x200

    private val itemsBase = 0x00400
    private val playedOffset = 0x01800
    private val miscOffset = 0x04200
    private val bpOffset = if (isOras) 0x04230 else 0x0423C
    private val currentBoxOffset = 0x0483F
    private val statusOffset = 0x14000
    private val partyOffset = 0x14200
    private val partyCountOffset = 0x14818
    private val zukanOffset = 0x15000
    private val boxOffset = if (isOras) 0x33000 else 0x22600

    override val boxCount: Int = 31
    override val boxSlotCount: Int = 30
    override val partyMaxSize: Int = 6
    override val generation: Int = 6
    override val supportsFullEditor: Boolean = true
    override val notes: String = "Full Gen 6 editor (Party, 31 PC Boxes, Trainer, Bag, Pokédex, unrestricted EVs/Stats/Abilities)."

    private data class PouchSpec(val name: String, val relOff: Int, val cap: Int, val maxCount: Int)
    private val pouchSpecs = if (isOras) {
        listOf(
            PouchSpec("Items", 0x000, 305, 999),
            PouchSpec("Medicine", 0x970, 54, 999),
            PouchSpec("TMs/HMs", 0x7C0, 107, 1),
            PouchSpec("Berries", 0xA70, 67, 999),
            PouchSpec("Key Items", 0x640, 47, 1)
        )
    } else {
        listOf(
            PouchSpec("Items", 0x000, 289, 999),
            PouchSpec("Medicine", 0x968, 51, 999),
            PouchSpec("TMs/HMs", 0x7C0, 105, 1),
            PouchSpec("Berries", 0xA68, 67, 999),
            PouchSpec("Key Items", 0x640, 32, 1)
        )
    }

    override var trainer: TrainerData = readTrainer()
    override val pockets: List<BagPocket> = readPockets()

    private fun readTrainer(): TrainerData = TrainerData(
        name = PkxCrypto.readUtf16(data, statusOffset + 0x48, 12),
        tid = Checksums.readU16LE(data, statusOffset + 0),
        sid = Checksums.readU16LE(data, statusOffset + 2),
        gender = data[statusOffset + 5].toInt() and 0xFF,
        language = (data[statusOffset + 0x2D].toInt() and 0xFF).coerceIn(1, 9),
        money = Checksums.readU32LE(data, miscOffset + 8).toInt(),
        bp = Checksums.readU16LE(data, bpOffset),
        badgesOrStamps = data[miscOffset + 0x0C].toInt() and 0xFF,
        maxBadgesBits = 8,
        playedHours = Checksums.readU16LE(data, playedOffset),
        playedMinutes = data[playedOffset + 2].toInt() and 0xFF,
        playedSeconds = data[playedOffset + 3].toInt() and 0xFF,
        currentBox = (data[currentBoxOffset].toInt() and 0xFF).coerceIn(0, boxCount - 1)
    )

    private fun writeTrainer() {
        Checksums.writeU16LE(data, statusOffset + 0, trainer.tid and 0xFFFF)
        Checksums.writeU16LE(data, statusOffset + 2, trainer.sid and 0xFFFF)
        data[statusOffset + 5] = (trainer.gender and 1).toByte()
        data[statusOffset + 0x2D] = trainer.language.coerceIn(1, 9).toByte()
        PkxCrypto.writeUtf16(data, statusOffset + 0x48, 12, trainer.name, 26)
        Checksums.writeU32LE(data, miscOffset + 8, trainer.money.coerceIn(0, 9_999_999).toLong())
        Checksums.writeU16LE(data, bpOffset, trainer.bp.coerceIn(0, 9999))
        data[miscOffset + 0x0C] = (trainer.badgesOrStamps and 0xFF).toByte()
        Checksums.writeU16LE(data, playedOffset, trainer.playedHours.coerceIn(0, 999))
        data[playedOffset + 2] = trainer.playedMinutes.coerceIn(0, 59).toByte()
        data[playedOffset + 3] = trainer.playedSeconds.coerceIn(0, 59).toByte()
        data[currentBoxOffset] = trainer.currentBox.coerceIn(0, boxCount - 1).toByte()
    }

    private fun readPockets(): List<BagPocket> = pouchSpecs.map { spec ->
        val list = mutableListOf<BagItem>()
        val base = itemsBase + spec.relOff
        for (i in 0 until spec.cap) {
            val id = Checksums.readU16LE(data, base + i * 4)
            val cnt = Checksums.readU16LE(data, base + i * 4 + 2)
            if (id > 0 && cnt > 0) {
                list.add(BagItem(id, cnt))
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
                if (it != null && it.itemId > 0 && it.count > 0) {
                    Checksums.writeU16LE(data, base + i * 4, it.itemId and 0xFFFF)
                    Checksums.writeU16LE(data, base + i * 4 + 2, it.count.coerceIn(1, spec.maxCount))
                } else {
                    Checksums.writeU16LE(data, base + i * 4, 0)
                    Checksums.writeU16LE(data, base + i * 4 + 2, 0)
                }
            }
        }
    }

    override val isChecksumValid: Boolean
        get() = blocks.indices.all { i ->
            val (off, len) = blocks[i]
            val stored = Checksums.readU16LE(data, tailOffset + 0x1A + i * 8)
            val calc = Checksums.crc16CcittFalse(data, off, len)
            stored == calc
        }

    override fun getParty(): List<PokemonEntry> {
        val count = (data[partyCountOffset].toInt() and 0xFF).coerceIn(0, 6)
        return (0 until 6).map { i ->
            val off = partyOffset + i * PkxCrypto.SIZE_PARTY
            val slice = data.copyOfRange(off, off + PkxCrypto.SIZE_PARTY)
            if (i >= count || PkxCrypto.isEmptySlot(slice)) {
                PokemonEntry(isEmpty = true, generation = 6)
            } else {
                PkxGen67Codec.decode(slice, isParty = true, gen = 6)
            }
        }
    }

    override fun setPartySlot(index: Int, entry: PokemonEntry) {
        require(index in 0 until 6)
        val off = partyOffset + index * PkxCrypto.SIZE_PARTY
        val enc = PkxGen67Codec.encode(entry, isParty = true)
        System.arraycopy(enc, 0, data, off, PkxCrypto.SIZE_PARTY)
        compactParty()
        if (!entry.isEmpty && entry.species in 1..721) {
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
                PokemonEntry(isEmpty = true, generation = 6)
            } else {
                PkxGen67Codec.decode(slice, isParty = false, gen = 6)
            }
        }
    }

    override fun setBoxSlot(boxIndex: Int, slotIndex: Int, entry: PokemonEntry) {
        require(boxIndex in 0 until boxCount && slotIndex in 0 until boxSlotCount)
        val off = boxOffset + (boxIndex * boxSlotCount + slotIndex) * PkxCrypto.SIZE_STORED
        val enc = PkxGen67Codec.encode(entry, isParty = false)
        System.arraycopy(enc, 0, data, off, PkxCrypto.SIZE_STORED)
        if (!entry.isEmpty && entry.species in 1..721) {
            markPokedexCaught(entry.species)
        }
    }

    private fun markPokedexCaught(species: Int) {
        val bit = species - 1
        val byteIdx = bit / 8
        val mask = 1 shl (bit % 8)
        data[zukanOffset + 0x08 + byteIdx] = (data[zukanOffset + 0x08 + byteIdx].toInt() or mask).toByte()
        data[zukanOffset + 0x68 + byteIdx] = (data[zukanOffset + 0x68 + byteIdx].toInt() or mask).toByte()
    }

    override fun unlockAllPokedex() {
        for (sp in 1..721) {
            markPokedexCaught(sp)
        }
    }

    override fun exportPokemonBytes(entry: PokemonEntry, isParty: Boolean): ByteArray =
        PkxGen67Codec.encode(entry, isParty)

    override fun importPokemonBytes(raw: ByteArray): PokemonEntry =
        PkxGen67Codec.decode(raw, isParty = raw.size >= PkxCrypto.SIZE_PARTY, gen = 6)

    override fun recalculateChecksums() {
        blocks.forEachIndexed { i, (off, len) ->
            val crc = Checksums.crc16CcittFalse(data, off, len)
            Checksums.writeU16LE(data, tailOffset + 0x1A + i * 8, crc)
        }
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
