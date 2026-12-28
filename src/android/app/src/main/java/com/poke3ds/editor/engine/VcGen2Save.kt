// Poké3DS - Built-in Universal 3DS Pokémon Save Editor
// Licensed under GPLv2 or any later version (see license.txt)
package com.poke3ds.editor.engine

/**
 * Virtual Console Gen 2 (Gold / Silver / Crystal) save editor (32,768 or 65,536 bytes).
 * Exact offsets, mirror bank copies, and dual 16-bit checksums verified against PKHeX.Core.
 */
class VcGen2Save(
    override val data: ByteArray,
    override val format: SaveFormat
) : PokemonSave {

    private val isCrystal = format == SaveFormat.VC_GEN2_C

    private val trainerBase = 0x2009
    private val tidOff = 0x2009
    private val otOff = 0x200B
    private val playtimeOff = 0x2053
    private val moneyOff = if (isCrystal) 0x23DC else 0x23DB
    private val badgesOff = if (isCrystal) 0x23E5 else 0x23E4
    private val tmOff = if (isCrystal) 0x23E7 else 0x23E6
    private val itemsOff = if (isCrystal) 0x2420 else 0x241F
    private val keyItemsOff = if (isCrystal) 0x244A else 0x2449
    private val ballsOff = if (isCrystal) 0x2465 else 0x2464
    private val pcItemsOff = if (isCrystal) 0x247F else 0x247E
    private val curBoxOff = if (isCrystal) 0x2700 else 0x2724
    private val partyOff = if (isCrystal) 0x2865 else 0x288A
    private val dexOwnedOff = if (isCrystal) 0x2A27 else 0x2A4C
    private val dexSeenOff = if (isCrystal) 0x2A47 else 0x2A6C
    private val curBoxDataOff = 0x2D10
    private val chkEndInclusive = if (isCrystal) 0x2B82 else 0x2D68
    private val chk1Off = if (isCrystal) 0x2D0D else 0x2D69
    private val chk2Off = if (isCrystal) 0x1F0D else 0x7E6D

    private val partyEntrySize = 48
    private val boxEntrySize = 32
    private val boxBlockSize = 0x450

    override val boxCount: Int = 14
    override val boxSlotCount: Int = 20
    override val partyMaxSize: Int = 6
    override val generation: Int = 2
    override val supportsFullEditor: Boolean = true
    override val notes: String = "Full Gen 2 VC editor with automatic backup mirror & dual checksum recalculation."

    override var trainer: TrainerData = readTrainer()
    override val pockets: List<BagPocket> = listOf(
        readStandardItems("Items", itemsOff, 20),
        readStandardItems("Key Items", keyItemsOff, 26),
        readStandardItems("Poké Balls", ballsOff, 12),
        readStandardItems("PC Items", pcItemsOff, 50)
    )

    private fun readTrainer(): TrainerData = TrainerData(
        name = PkxCrypto.readGen12String(data, otOff, 11),
        tid = Checksums.readU16BE(data, tidOff),
        money = Checksums.readU24BE(data, moneyOff),
        badgesOrStamps = Checksums.readU16LE(data, badgesOff),
        maxBadgesBits = 16,
        playedHours = data[playtimeOff].toInt() and 0xFF,
        playedMinutes = data[playtimeOff + 1].toInt() and 0xFF,
        playedSeconds = data[playtimeOff + 2].toInt() and 0xFF,
        currentBox = (data[curBoxOff].toInt() and 0xFF).coerceIn(0, 13)
    )

    private fun writeTrainer() {
        Checksums.writeU16BE(data, tidOff, trainer.tid and 0xFFFF)
        PkxCrypto.writeGen12String(data, otOff, 11, trainer.name, 7)
        Checksums.writeU24BE(data, moneyOff, trainer.money.coerceIn(0, 999_999))
        Checksums.writeU16LE(data, badgesOff, trainer.badgesOrStamps and 0xFFFF)
        data[playtimeOff] = trainer.playedHours.coerceIn(0, 255).toByte()
        data[playtimeOff + 1] = trainer.playedMinutes.coerceIn(0, 59).toByte()
        data[playtimeOff + 2] = trainer.playedSeconds.coerceIn(0, 59).toByte()
        data[curBoxOff] = trainer.currentBox.coerceIn(0, 13).toByte()
    }

    private fun readStandardItems(name: String, offset: Int, cap: Int): BagPocket {
        val count = (data[offset].toInt() and 0xFF).coerceIn(0, cap)
        val items = mutableListOf<BagItem>()
        for (i in 0 until count) {
            val id = data[offset + 1 + i * 2].toInt() and 0xFF
            val qty = data[offset + 2 + i * 2].toInt() and 0xFF
            if (id in 1..254 && qty > 0) items.add(BagItem(id, qty))
        }
        return BagPocket(name, cap, 99, items)
    }

    private fun writeStandardItems(pocket: BagPocket, offset: Int, cap: Int) {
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
        val cur = data[curBoxOff].toInt() and 0xFF
        return if (boxIndex == cur) curBoxDataOff
        else if (boxIndex < 7) 0x4000 + boxIndex * boxBlockSize
        else 0x6000 + (boxIndex - 7) * boxBlockSize
    }

    private fun decodeStruct(entryOff: Int, otNameOff: Int, nickNameOff: Int, isParty: Boolean): PokemonEntry {
        val species = data[entryOff].toInt() and 0xFF
        if (species !in 1..251) return PokemonEntry(isEmpty = true, generation = 2)
        val moves = IntArray(4) { i -> data[entryOff + 0x02 + i].toInt() and 0xFF }
        val ppUps = IntArray(4) { i -> (data[entryOff + 0x17 + i].toInt() and 0xC0) ushr 6 }
        val pps = IntArray(4) { i -> data[entryOff + 0x17 + i].toInt() and 0x3F }
        val dvHi = data[entryOff + 0x15].toInt() and 0xFF
        val dvLo = data[entryOff + 0x16].toInt() and 0xFF
        val dvAtk = dvHi ushr 4; val dvDef = dvHi and 0xF
        val dvSpe = dvLo ushr 4; val dvSpc = dvLo and 0xF
        val dvHp = ((dvAtk and 1) shl 3) or ((dvDef and 1) shl 2) or ((dvSpe and 1) shl 1) or (dvSpc and 1)
        val isShiny = dvDef == 10 && dvSpe == 10 && dvSpc == 10 && (dvAtk in setOf(2, 3, 6, 7, 10, 11, 14, 15))
        val evs = IntArray(6) { i ->
            val idx = if (i == 5) 4 else i
            Checksums.readU16BE(data, entryOff + 0x0B + idx * 2)
        }
        val e = PokemonEntry(
            isEmpty = false,
            generation = 2,
            species = species,
            heldItem = data[entryOff + 0x01].toInt() and 0xFF,
            nickname = PkxCrypto.readGen12String(data, nickNameOff, 11),
            isNicknamed = true,
            otName = PkxCrypto.readGen12String(data, otNameOff, 11),
            tid = Checksums.readU16BE(data, entryOff + 0x06),
            exp = Checksums.readU24BE(data, entryOff + 0x08).toLong(),
            moves = moves,
            movePps = pps,
            movePpUps = ppUps,
            ivs = intArrayOf(dvHp, dvAtk, dvDef, dvSpe, dvSpc, dvSpc),
            evs = evs,
            friendship = data[entryOff + 0x1B].toInt() and 0xFF,
            pokerusState = data[entryOff + 0x1C].toInt() and 0xFF,
            level = (data[entryOff + 0x1F].toInt() and 0xFF).coerceIn(1, 100),
            isShiny = isShiny
        )
        if (isParty) {
            e.hasPartyStats = true
            e.statHpCurrent = Checksums.readU16BE(data, entryOff + 0x22)
            e.statHpMax = Checksums.readU16BE(data, entryOff + 0x24)
            e.statAtk = Checksums.readU16BE(data, entryOff + 0x26)
            e.statDef = Checksums.readU16BE(data, entryOff + 0x28)
            e.statSpe = Checksums.readU16BE(data, entryOff + 0x2A)
            e.statSpa = Checksums.readU16BE(data, entryOff + 0x2C)
            e.statSpd = Checksums.readU16BE(data, entryOff + 0x2E)
        }
        return e
    }

    private fun encodeStruct(entry: PokemonEntry, entryOff: Int, otNameOff: Int, nickNameOff: Int, spListOff: Int, isParty: Boolean) {
        data[spListOff] = entry.species.coerceIn(1, 251).toByte()
        data[entryOff] = entry.species.coerceIn(1, 251).toByte()
        data[entryOff + 0x01] = entry.heldItem.coerceIn(0, 255).toByte()
        for (i in 0 until 4) {
            data[entryOff + 0x02 + i] = entry.moves[i].coerceIn(0, 251).toByte()
            data[entryOff + 0x17 + i] = ((entry.movePps[i].coerceIn(0, 63)) or ((entry.movePpUps[i].coerceIn(0, 3)) shl 6)).toByte()
        }
        Checksums.writeU16BE(data, entryOff + 0x06, entry.tid and 0xFFFF)
        Checksums.writeU24BE(data, entryOff + 0x08, entry.exp.coerceIn(0L, 0xFFFFFFL).toInt())
        for (i in 0 until 5) {
            Checksums.writeU16BE(data, entryOff + 0x0B + i * 2, entry.evs[i].coerceIn(0, 65535))
        }
        val dvAtk = if (entry.isShiny) 15 else entry.ivs[1].coerceIn(0, 15)
        val dvDef = if (entry.isShiny) 10 else entry.ivs[2].coerceIn(0, 15)
        val dvSpe = if (entry.isShiny) 10 else entry.ivs[3].coerceIn(0, 15)
        val dvSpc = if (entry.isShiny) 10 else entry.ivs[4].coerceIn(0, 15)
        data[entryOff + 0x15] = ((dvAtk shl 4) or dvDef).toByte()
        data[entryOff + 0x16] = ((dvSpe shl 4) or dvSpc).toByte()
        data[entryOff + 0x1B] = entry.friendship.coerceIn(0, 255).toByte()
        data[entryOff + 0x1C] = (entry.pokerusState and 0xFF).toByte()
        data[entryOff + 0x1F] = entry.level.coerceIn(1, 100).toByte()
        if (isParty) {
            val calc = GameData.calculateGen12Stats(entry)
            val hpMax = if (entry.hasPartyStats && entry.statHpMax > 0) entry.statHpMax else calc[0]
            val hpCur = if (entry.hasPartyStats && entry.statHpCurrent > 0) entry.statHpCurrent else hpMax
            Checksums.writeU16BE(data, entryOff + 0x22, hpCur.coerceIn(0, 65535))
            Checksums.writeU16BE(data, entryOff + 0x24, hpMax.coerceIn(1, 65535))
            Checksums.writeU16BE(data, entryOff + 0x26, (if (entry.hasPartyStats && entry.statAtk > 0) entry.statAtk else calc[1]).coerceIn(1, 65535))
            Checksums.writeU16BE(data, entryOff + 0x28, (if (entry.hasPartyStats && entry.statDef > 0) entry.statDef else calc[2]).coerceIn(1, 65535))
            Checksums.writeU16BE(data, entryOff + 0x2A, (if (entry.hasPartyStats && entry.statSpe > 0) entry.statSpe else calc[3]).coerceIn(1, 65535))
            Checksums.writeU16BE(data, entryOff + 0x2C, (if (entry.hasPartyStats && entry.statSpa > 0) entry.statSpa else calc[4]).coerceIn(1, 65535))
            Checksums.writeU16BE(data, entryOff + 0x2E, (if (entry.hasPartyStats && entry.statSpd > 0) entry.statSpd else calc[5]).coerceIn(1, 65535))
        }
        PkxCrypto.writeGen12String(data, otNameOff, 11, entry.otName.ifBlank { trainer.name }, 7)
        PkxCrypto.writeGen12String(data, nickNameOff, 11, entry.nickname.ifBlank { GameData.speciesName(entry.species) }, 10)
        markPokedex(entry.species)
    }

    override val isChecksumValid: Boolean
        get() {
            val calc = Checksums.gen2Checksum(data, trainerBase, chkEndInclusive)
            val s1 = Checksums.readU16LE(data, chk1Off)
            val s2 = if (chk2Off + 2 <= data.size) Checksums.readU16LE(data, chk2Off) else s1
            return calc == s1 && calc == s2
        }

    override fun getParty(): List<PokemonEntry> {
        val count = (data[partyOff].toInt() and 0xFF).coerceIn(0, 6)
        return (0 until 6).map { i ->
            if (i >= count) PokemonEntry(isEmpty = true, generation = 2)
            else decodeStruct(
                partyOff + 8 + i * partyEntrySize,
                partyOff + 8 + 6 * partyEntrySize + i * 11,
                partyOff + 8 + 6 * partyEntrySize + 6 * 11 + i * 11,
                true
            )
        }
    }

    override fun setPartySlot(index: Int, entry: PokemonEntry) {
        val list = getParty().filter { !it.isEmpty && it.species > 0 }.toMutableList()
        if (entry.isEmpty || entry.species <= 0) {
            if (index < list.size) list.removeAt(index)
        } else {
            if (index < list.size) list[index] = entry.copyEntry()
            else if (list.size < 6) list.add(entry.copyEntry())
        }
        data[partyOff] = list.size.toByte()
        for (i in 0 until 7) data[partyOff + 1 + i] = 0xFF.toByte()
        for (i in list.indices) {
            encodeStruct(
                list[i],
                partyOff + 8 + i * partyEntrySize,
                partyOff + 8 + 6 * partyEntrySize + i * 11,
                partyOff + 8 + 6 * partyEntrySize + 6 * 11 + i * 11,
                partyOff + 1 + i,
                true
            )
        }
        data[partyOff + 1 + list.size] = 0xFF.toByte()
    }

    override fun getBox(boxIndex: Int): List<PokemonEntry> {
        val base = boxBaseOffset(boxIndex)
        val count = (data[base].toInt() and 0xFF).coerceIn(0, 20)
        return (0 until 20).map { i ->
            if (i >= count) PokemonEntry(isEmpty = true, generation = 2)
            else decodeStruct(
                base + 22 + i * boxEntrySize,
                base + 22 + 20 * boxEntrySize + i * 11,
                base + 22 + 20 * boxEntrySize + 20 * 11 + i * 11,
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
                base + 22 + i * boxEntrySize,
                base + 22 + 20 * boxEntrySize + i * 11,
                base + 22 + 20 * boxEntrySize + 20 * 11 + i * 11,
                base + 1 + i,
                false
            )
        }
        data[base + 1 + list.size] = 0xFF.toByte()
    }

    private fun markPokedex(species: Int) {
        if (species !in 1..251) return
        val bit = species - 1
        val b = bit / 8
        val m = 1 shl (bit % 8)
        data[dexOwnedOff + b] = (data[dexOwnedOff + b].toInt() or m).toByte()
        data[dexSeenOff + b] = (data[dexSeenOff + b].toInt() or m).toByte()
    }

    override fun unlockAllPokedex() {
        for (sp in 1..251) markPokedex(sp)
    }

    override fun exportPokemonBytes(entry: PokemonEntry, isParty: Boolean): ByteArray = ByteArray(0)
    override fun importPokemonBytes(raw: ByteArray): PokemonEntry = PokemonEntry(isEmpty = true, generation = 2)

    override fun recalculateChecksums() {
        val chk = Checksums.gen2Checksum(data, trainerBase, chkEndInclusive)
        Checksums.writeU16LE(data, chk1Off, chk)
        if (isCrystal) {
            System.arraycopy(data, 0x2009, data, 0x1209, 0xB7A)
            Checksums.writeU16LE(data, 0x1F0D, chk)
        } else if (data.size >= 0x8000) {
            System.arraycopy(data, 0x2009, data, 0x15C7, 0x222F - 0x2009)
            System.arraycopy(data, 0x222F, data, 0x3D69, 0x23D9 - 0x222F)
            System.arraycopy(data, 0x23D9, data, 0x0C6B, 0x2856 - 0x23D9)
            System.arraycopy(data, 0x2856, data, 0x7E39, 0x288A - 0x2856)
            System.arraycopy(data, 0x288A, data, 0x10E8, 0x2D69 - 0x288A)
            Checksums.writeU16LE(data, 0x7E6D, chk)
        }
    }

    override fun toFinalBytes(): ByteArray {
        writeTrainer()
        writeStandardItems(pockets[0], itemsOff, 20)
        writeStandardItems(pockets[1], keyItemsOff, 26)
        writeStandardItems(pockets[2], ballsOff, 12)
        writeStandardItems(pockets[3], pcItemsOff, 50)
        recalculateChecksums()
        return data.copyOf()
    }
}
