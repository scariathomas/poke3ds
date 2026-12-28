// Poké3DS - Built-in Universal 3DS Pokémon Save Editor
// Licensed under GPLv2 or any later version (see license.txt)
package com.poke3ds.editor.engine

/**
 * Virtual Console Gen 1 (Pokémon Red / Blue / Yellow / Green) save editor (32,768 bytes).
 * Supports Party (6), PC Boxes (12 x 20), Trainer, BCD Money, Badges, Bag, PC Items, Pokédex,
 * DVs (0..15 + Shiny DV preset), Stat Exp (0..65535), direct live stats override, and exact checksum.
 */
class VcGen1Save(
    override val data: ByteArray,
    override val format: SaveFormat = SaveFormat.VC_GEN1
) : PokemonSave {

    companion object {
        const val SIZE = 0x8000
        private const val OT_OFFSET = 0x2598
        private const val DEX_OWNED_OFFSET = 0x25A3
        private const val DEX_SEEN_OFFSET = 0x25B6
        private const val BAG_OFFSET = 0x25C9
        private const val MONEY_OFFSET = 0x25F3
        private const val BADGES_OFFSET = 0x2602
        private const val TID_OFFSET = 0x2605
        private const val PC_ITEMS_OFFSET = 0x27E6
        private const val CUR_BOX_OFFSET = 0x284C
        private const val PLAYTIME_OFFSET = 0x2CED
        private const val PARTY_OFFSET = 0x2F2C
        private const val CUR_BOX_DATA_OFFSET = 0x30C0
        private const val CHECKSUM_OFFSET = 0x3523

        private const val PARTY_ENTRY_SIZE = 44
        private const val BOX_ENTRY_SIZE = 33
        private const val BOX_BLOCK_SIZE = 0x462
    }

    override val boxCount: Int = 12
    override val boxSlotCount: Int = 20
    override val partyMaxSize: Int = 6
    override val generation: Int = 1
    override val supportsFullEditor: Boolean = true
    override val notes: String = "Full Gen 1 VC editor (Party, 12 Boxes, Trainer, Badges, Money, Items, Pokédex, DVs/Shiny, Stat Exp up to 65535)."

    override var trainer: TrainerData = readTrainer()
    override val pockets: List<BagPocket> = listOf(
        readItemList("Bag Items", BAG_OFFSET, 20),
        readItemList("PC Items", PC_ITEMS_OFFSET, 50)
    )

    private fun readTrainer(): TrainerData = TrainerData(
        name = PkxCrypto.readGen12String(data, OT_OFFSET, 11),
        tid = Checksums.readU16BE(data, TID_OFFSET),
        sid = 0,
        gender = 0,
        money = PkxCrypto.readBcd(data, MONEY_OFFSET, 3),
        bp = 0,
        badgesOrStamps = data[BADGES_OFFSET].toInt() and 0xFF,
        maxBadgesBits = 8,
        playedHours = data[PLAYTIME_OFFSET].toInt() and 0xFF,
        playedMinutes = data[PLAYTIME_OFFSET + 2].toInt() and 0xFF,
        playedSeconds = data[PLAYTIME_OFFSET + 3].toInt() and 0xFF,
        currentBox = (data[CUR_BOX_OFFSET].toInt() and 0x7F).coerceIn(0, 11)
    )

    private fun writeTrainer() {
        PkxCrypto.writeGen12String(data, OT_OFFSET, 11, trainer.name, 7)
        Checksums.writeU16BE(data, TID_OFFSET, trainer.tid and 0xFFFF)
        PkxCrypto.writeBcd(data, MONEY_OFFSET, 3, trainer.money.coerceIn(0, 999_999))
        data[BADGES_OFFSET] = (trainer.badgesOrStamps and 0xFF).toByte()
        data[PLAYTIME_OFFSET] = trainer.playedHours.coerceIn(0, 255).toByte()
        data[PLAYTIME_OFFSET + 2] = trainer.playedMinutes.coerceIn(0, 59).toByte()
        data[PLAYTIME_OFFSET + 3] = trainer.playedSeconds.coerceIn(0, 59).toByte()
        val boxFlag = data[CUR_BOX_OFFSET].toInt() and 0x80
        data[CUR_BOX_OFFSET] = (boxFlag or (trainer.currentBox.coerceIn(0, 11))).toByte()
    }

    private fun readItemList(name: String, offset: Int, cap: Int): BagPocket {
        val count = (data[offset].toInt() and 0xFF).coerceIn(0, cap)
        val items = mutableListOf<BagItem>()
        for (i in 0 until count) {
            val id = data[offset + 1 + i * 2].toInt() and 0xFF
            val qty = data[offset + 2 + i * 2].toInt() and 0xFF
            if (id in 1..254 && qty > 0) items.add(BagItem(id, qty))
        }
        return BagPocket(name, cap, 99, items)
    }

    private fun writeItemList(pocket: BagPocket, offset: Int, cap: Int) {
        val clean = pocket.items.filter { it.itemId in 1..254 && it.count > 0 }.take(cap)
        data[offset] = clean.size.toByte()
        for (i in 0 until cap) {
            val it = clean.getOrNull(i)
            if (it != null) {
                data[offset + 1 + i * 2] = (it.itemId and 0xFF).toByte()
                data[offset + 2 + i * 2] = it.count.coerceIn(1, 99).toByte()
            } else {
                data[offset + 1 + i * 2] = 0
                data[offset + 2 + i * 2] = 0
            }
        }
        data[offset + 1 + clean.size * 2] = 0xFF.toByte()
    }

    private fun boxBaseOffset(boxIndex: Int): Int {
        val cur = data[CUR_BOX_OFFSET].toInt() and 0x7F
        return if (boxIndex == cur) {
            CUR_BOX_DATA_OFFSET
        } else if (boxIndex < 6) {
            0x4000 + boxIndex * BOX_BLOCK_SIZE
        } else {
            0x6000 + (boxIndex - 6) * BOX_BLOCK_SIZE
        }
    }

    private fun decodeStruct(base: Int, entryOff: Int, entrySize: Int, otOff: Int, nickOff: Int, isParty: Boolean): PokemonEntry {
        val spInternal = data[entryOff].toInt() and 0xFF
        val species = GameData.gen1IntToDex.getOrNull(spInternal) ?: 0
        if (species <= 0) return PokemonEntry(isEmpty = true, generation = 1)

        val moves = IntArray(4) { i -> data[entryOff + 0x08 + i].toInt() and 0xFF }
        val ppUps = IntArray(4) { i -> (data[entryOff + 0x1D + i].toInt() and 0xC0) ushr 6 }
        val pps = IntArray(4) { i -> data[entryOff + 0x1D + i].toInt() and 0x3F }
        val dvHi = data[entryOff + 0x1B].toInt() and 0xFF
        val dvLo = data[entryOff + 0x1C].toInt() and 0xFF
        val dvAtk = dvHi ushr 4
        val dvDef = dvHi and 0xF
        val dvSpe = dvLo ushr 4
        val dvSpc = dvLo and 0xF
        val dvHp = ((dvAtk and 1) shl 3) or ((dvDef and 1) shl 2) or ((dvSpe and 1) shl 1) or (dvSpc and 1)
        val isShiny = dvDef == 10 && dvSpe == 10 && dvSpc == 10 && (dvAtk in setOf(2, 3, 6, 7, 10, 11, 14, 15))

        val evs = IntArray(6) { i ->
            val idx = if (i == 5) 4 else i // Gen 1 shares Special
            Checksums.readU16BE(data, entryOff + 0x11 + idx * 2)
        }
        val exp = Checksums.readU24BE(data, entryOff + 0x0E).toLong()
        val level = (if (isParty) data[entryOff + 0x21].toInt() and 0xFF else data[entryOff + 0x03].toInt() and 0xFF).coerceIn(1, 100)

        val entry = PokemonEntry(
            isEmpty = false,
            generation = 1,
            species = species,
            nickname = PkxCrypto.readGen12String(data, nickOff, 11),
            isNicknamed = true,
            otName = PkxCrypto.readGen12String(data, otOff, 11),
            tid = Checksums.readU16BE(data, entryOff + 0x0C),
            level = level,
            exp = exp,
            moves = moves,
            movePps = pps,
            movePpUps = ppUps,
            ivs = intArrayOf(dvHp, dvAtk, dvDef, dvSpe, dvSpc, dvSpc),
            evs = evs,
            isShiny = isShiny
        )
        if (isParty) {
            entry.hasPartyStats = true
            entry.statHpCurrent = Checksums.readU16BE(data, entryOff + 0x01)
            entry.statHpMax = Checksums.readU16BE(data, entryOff + 0x22)
            entry.statAtk = Checksums.readU16BE(data, entryOff + 0x24)
            entry.statDef = Checksums.readU16BE(data, entryOff + 0x26)
            entry.statSpe = Checksums.readU16BE(data, entryOff + 0x28)
            entry.statSpa = Checksums.readU16BE(data, entryOff + 0x2A)
            entry.statSpd = entry.statSpa
        }
        return entry
    }

    private fun encodeStruct(entry: PokemonEntry, entryOff: Int, otOff: Int, nickOff: Int, speciesListOff: Int, isParty: Boolean) {
        val spInt = GameData.gen1DexToInt.getOrNull(entry.species) ?: 0
        data[speciesListOff] = spInt.toByte()
        data[entryOff] = spInt.toByte()
        val calc = GameData.calculateGen12Stats(entry)
        val hpMax = if (entry.hasPartyStats && entry.statHpMax > 0) entry.statHpMax else calc[0]
        val hpCur = if (entry.hasPartyStats && entry.statHpCurrent > 0) entry.statHpCurrent else hpMax
        Checksums.writeU16BE(data, entryOff + 0x01, hpCur.coerceIn(0, 65535))
        data[entryOff + 0x03] = entry.level.coerceIn(1, 100).toByte()
        data[entryOff + 0x04] = 0 // status
        val bs = GameData.getBaseStats(entry.species, 6)
        data[entryOff + 0x05] = bs[6].toByte()
        data[entryOff + 0x06] = bs[7].toByte()
        data[entryOff + 0x07] = 45 // catch rate
        for (i in 0 until 4) {
            data[entryOff + 0x08 + i] = entry.moves[i].coerceIn(0, 165).toByte()
            val ppByte = (entry.movePps[i].coerceIn(0, 63)) or ((entry.movePpUps[i].coerceIn(0, 3)) shl 6)
            data[entryOff + 0x1D + i] = ppByte.toByte()
        }
        Checksums.writeU16BE(data, entryOff + 0x0C, entry.tid and 0xFFFF)
        Checksums.writeU24BE(data, entryOff + 0x0E, entry.exp.coerceIn(0L, 0xFFFFFFL).toInt())
        for (i in 0 until 5) {
            Checksums.writeU16BE(data, entryOff + 0x11 + i * 2, entry.evs[i].coerceIn(0, 65535))
        }
        val dvAtk = if (entry.isShiny) 15 else entry.ivs[1].coerceIn(0, 15)
        val dvDef = if (entry.isShiny) 10 else entry.ivs[2].coerceIn(0, 15)
        val dvSpe = if (entry.isShiny) 10 else entry.ivs[3].coerceIn(0, 15)
        val dvSpc = if (entry.isShiny) 10 else entry.ivs[4].coerceIn(0, 15)
        data[entryOff + 0x1B] = ((dvAtk shl 4) or dvDef).toByte()
        data[entryOff + 0x1C] = ((dvSpe shl 4) or dvSpc).toByte()
        if (isParty) {
            data[entryOff + 0x21] = entry.level.coerceIn(1, 100).toByte()
            Checksums.writeU16BE(data, entryOff + 0x22, hpMax.coerceIn(1, 65535))
            Checksums.writeU16BE(data, entryOff + 0x24, (if (entry.hasPartyStats && entry.statAtk > 0) entry.statAtk else calc[1]).coerceIn(1, 65535))
            Checksums.writeU16BE(data, entryOff + 0x26, (if (entry.hasPartyStats && entry.statDef > 0) entry.statDef else calc[2]).coerceIn(1, 65535))
            Checksums.writeU16BE(data, entryOff + 0x28, (if (entry.hasPartyStats && entry.statSpe > 0) entry.statSpe else calc[3]).coerceIn(1, 65535))
            Checksums.writeU16BE(data, entryOff + 0x2A, (if (entry.hasPartyStats && entry.statSpa > 0) entry.statSpa else calc[4]).coerceIn(1, 65535))
        }
        PkxCrypto.writeGen12String(data, otOff, 11, entry.otName.ifBlank { trainer.name }, 7)
        PkxCrypto.writeGen12String(data, nickOff, 11, entry.nickname.ifBlank { GameData.speciesName(entry.species) }, 10)
        markPokedex(entry.species)
    }

    override val isChecksumValid: Boolean
        get() = (data[CHECKSUM_OFFSET].toInt() and 0xFF) == Checksums.gen1Checksum(data, OT_OFFSET, CHECKSUM_OFFSET)

    override fun getParty(): List<PokemonEntry> {
        val count = (data[PARTY_OFFSET].toInt() and 0xFF).coerceIn(0, 6)
        return (0 until 6).map { i ->
            if (i >= count) PokemonEntry(isEmpty = true, generation = 1)
            else decodeStruct(
                PARTY_OFFSET,
                PARTY_OFFSET + 8 + i * PARTY_ENTRY_SIZE,
                PARTY_ENTRY_SIZE,
                PARTY_OFFSET + 8 + 6 * PARTY_ENTRY_SIZE + i * 11,
                PARTY_OFFSET + 8 + 6 * PARTY_ENTRY_SIZE + 6 * 11 + i * 11,
                true
            )
        }
    }

    override fun setPartySlot(index: Int, entry: PokemonEntry) {
        val count = (data[PARTY_OFFSET].toInt() and 0xFF).coerceIn(0, 6)
        if (entry.isEmpty || entry.species <= 0) {
            // Zero slot and shift down
            val list = getParty().toMutableList()
            if (index < list.size) list.removeAt(index)
            rewriteParty(list.filter { !it.isEmpty && it.species > 0 })
        } else {
            val list = getParty().filter { !it.isEmpty && it.species > 0 }.toMutableList()
            if (index < list.size) list[index] = entry.copyEntry()
            else if (list.size < 6) list.add(entry.copyEntry())
            rewriteParty(list)
        }
    }

    private fun rewriteParty(list: List<PokemonEntry>) {
        val n = list.size.coerceIn(0, 6)
        data[PARTY_OFFSET] = n.toByte()
        for (i in 0 until 7) data[PARTY_OFFSET + 1 + i] = 0xFF.toByte()
        for (i in 0 until n) {
            encodeStruct(
                list[i],
                PARTY_OFFSET + 8 + i * PARTY_ENTRY_SIZE,
                PARTY_OFFSET + 8 + 6 * PARTY_ENTRY_SIZE + i * 11,
                PARTY_OFFSET + 8 + 6 * PARTY_ENTRY_SIZE + 6 * 11 + i * 11,
                PARTY_OFFSET + 1 + i,
                true
            )
        }
        data[PARTY_OFFSET + 1 + n] = 0xFF.toByte()
    }

    override fun getBox(boxIndex: Int): List<PokemonEntry> {
        val base = boxBaseOffset(boxIndex)
        val count = (data[base].toInt() and 0xFF).coerceIn(0, 20)
        return (0 until 20).map { i ->
            if (i >= count) PokemonEntry(isEmpty = true, generation = 1)
            else decodeStruct(
                base,
                base + 22 + i * BOX_ENTRY_SIZE,
                BOX_ENTRY_SIZE,
                base + 22 + 20 * BOX_ENTRY_SIZE + i * 11,
                base + 22 + 20 * BOX_ENTRY_SIZE + 20 * 11 + i * 11,
                false
            )
        }
    }

    override fun setBoxSlot(boxIndex: Int, slotIndex: Int, entry: PokemonEntry) {
        val list = getBox(boxIndex).filter { !it.isEmpty && it.species > 0 }.toMutableList()
        if (entry.isEmpty || entry.species <= 0) {
            if (slotIndex < list.size) list.removeAt(slotIndex)
        } else {
            if (slotIndex < list.size) list[slotIndex] = entry.copyEntry()
            else if (list.size < 20) list.add(entry.copyEntry())
        }
        val base = boxBaseOffset(boxIndex)
        data[base] = list.size.toByte()
        for (i in 0 until 21) data[base + 1 + i] = 0xFF.toByte()
        for (i in list.indices) {
            encodeStruct(
                list[i],
                base + 22 + i * BOX_ENTRY_SIZE,
                base + 22 + 20 * BOX_ENTRY_SIZE + i * 11,
                base + 22 + 20 * BOX_ENTRY_SIZE + 20 * 11 + i * 11,
                base + 1 + i,
                false
            )
        }
        data[base + 1 + list.size] = 0xFF.toByte()
    }

    private fun markPokedex(species: Int) {
        if (species !in 1..151) return
        val bit = species - 1
        val b = bit / 8
        val m = 1 shl (bit % 8)
        data[DEX_OWNED_OFFSET + b] = (data[DEX_OWNED_OFFSET + b].toInt() or m).toByte()
        data[DEX_SEEN_OFFSET + b] = (data[DEX_SEEN_OFFSET + b].toInt() or m).toByte()
    }

    override fun unlockAllPokedex() {
        for (sp in 1..151) markPokedex(sp)
    }

    override fun exportPokemonBytes(entry: PokemonEntry, isParty: Boolean): ByteArray = ByteArray(0)
    override fun importPokemonBytes(raw: ByteArray): PokemonEntry = PokemonEntry(isEmpty = true, generation = 1)

    override fun recalculateChecksums() {
        data[CHECKSUM_OFFSET] = Checksums.gen1Checksum(data, OT_OFFSET, CHECKSUM_OFFSET).toByte()
    }

    override fun toFinalBytes(): ByteArray {
        writeTrainer()
        writeItemList(pockets[0], BAG_OFFSET, 20)
        writeItemList(pockets[1], PC_ITEMS_OFFSET, 50)
        recalculateChecksums()
        return data.copyOf()
    }
}
