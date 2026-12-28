// Poké3DS - Built-in Universal 3DS Pokémon Save Editor
// Licensed under GPLv2 or any later version (see license.txt)
package com.poke3ds.editor.engine

/**
 * Shared PK6/PK7 codec for Gen 6 (X/Y/OR/AS) and Gen 7 (Sun/Moon/US/UM).
 * Exact decrypted layout verified directly against PKHeX.Core.
 */
object PkxGen67Codec {
    fun decode(encrypted: ByteArray, isParty: Boolean, gen: Int): PokemonEntry {
        val dec = PkxCrypto.decrypt(encrypted, isParty)
        val species = Checksums.readU16LE(dec, 0x08)
        if (species == 0) {
            return PokemonEntry(isEmpty = true, generation = gen)
        }
        val tid = Checksums.readU16LE(dec, 0x0C)
        val sid = Checksums.readU16LE(dec, 0x0E)
        val pid = Checksums.readU32LE(dec, 0x18)
        val flags = dec[0x1D].toInt() and 0xFF
        val gender = when {
            (flags and 0x04) != 0 -> 2
            (flags and 0x02) != 0 -> 1
            else -> 0
        }
        val form = flags ushr 3

        val evs = IntArray(6) { i -> dec[0x1E + i].toInt() and 0xFF }
        val iv32 = Checksums.readU32LE(dec, 0x74)
        val ivs = IntArray(6) { i -> ((iv32 ushr (i * 5)) and 0x1FL).toInt() }
        val isEgg = ((iv32 ushr 30) and 1L) != 0L
        val isNicknamed = ((iv32 ushr 31) and 1L) != 0L

        val moves = IntArray(4) { i -> Checksums.readU16LE(dec, 0x5A + i * 2) }
        val movePps = IntArray(4) { i -> dec[0x62 + i].toInt() and 0xFF }
        val movePpUps = IntArray(4) { i -> dec[0x66 + i].toInt() and 0xFF }
        val relearnMoves = IntArray(4) { i -> Checksums.readU16LE(dec, 0x6A + i * 2) }

        val htByte = dec[0xDE].toInt() and 0xFF
        // PK7 HyperTraining order at 0xDE: bit0=HP, bit1=Atk, bit2=Def, bit3=SpA, bit4=SpD, bit5=Spe
        // Map to our [HP, Atk, Def, Spe, SpA, SpD] order:
        val hyperTrained = booleanArrayOf(
            (htByte and 0x01) != 0,
            (htByte and 0x02) != 0,
            (htByte and 0x04) != 0,
            (htByte and 0x20) != 0,
            (htByte and 0x08) != 0,
            (htByte and 0x10) != 0
        )

        val exp = Checksums.readU32LE(dec, 0x10)
        val growth = GameData.getExpGrowth(species, gen)
        val metByte = dec[0xDD].toInt() and 0xFF

        val entry = PokemonEntry(
            isEmpty = false,
            generation = gen,
            species = species,
            form = form,
            nickname = PkxCrypto.readUtf16(dec, 0x40, 12),
            isNicknamed = isNicknamed,
            otName = PkxCrypto.readUtf16(dec, 0xB0, 12),
            tid = tid,
            sid = sid,
            level = if (isParty) (dec[0xEC].toInt() and 0xFF).coerceIn(1, 100) else GameData.levelFromExp(exp, growth),
            exp = exp,
            nature = (dec[0x1C].toInt() and 0xFF).coerceIn(0, 24),
            ability = dec[0x14].toInt() and 0xFF,
            abilityNumber = dec[0x15].toInt() and 0xFF,
            heldItem = Checksums.readU16LE(dec, 0x0A),
            ball = dec[0xDC].toInt() and 0xFF,
            gender = gender,
            isEgg = isEgg,
            isShiny = PkxCrypto.isShiny(tid, sid, pid),
            encryptionConstant = Checksums.readU32LE(dec, 0x00),
            pid = pid,
            friendship = dec[0xCA].toInt() and 0xFF,
            language = dec[0xE3].toInt() and 0xFF,
            version = dec[0xDF].toInt() and 0xFF,
            metLevel = metByte and 0x7F,
            metLocation = Checksums.readU16LE(dec, 0xDA),
            pokerusState = dec[0x2B].toInt() and 0xFF,
            moves = moves,
            movePps = movePps,
            movePpUps = movePpUps,
            relearnMoves = relearnMoves,
            ivs = ivs,
            evs = evs,
            hyperTrained = hyperTrained,
            rawDecrypted = dec
        )
        if (isParty) {
            entry.hasPartyStats = true
            entry.statHpCurrent = Checksums.readU16LE(dec, 0xF0)
            entry.statHpMax = Checksums.readU16LE(dec, 0xF2)
            entry.statAtk = Checksums.readU16LE(dec, 0xF4)
            entry.statDef = Checksums.readU16LE(dec, 0xF6)
            entry.statSpe = Checksums.readU16LE(dec, 0xF8)
            entry.statSpa = Checksums.readU16LE(dec, 0xFA)
            entry.statSpd = Checksums.readU16LE(dec, 0xFC)
        }
        return entry
    }

    fun encode(entry: PokemonEntry, isParty: Boolean): ByteArray {
        val size = if (isParty) PkxCrypto.SIZE_PARTY else PkxCrypto.SIZE_STORED
        if (entry.isEmpty || entry.species <= 0) {
            return PkxCrypto.emptySlotBytes(isParty)
        }
        val dec = ByteArray(size)
        entry.rawDecrypted?.let { prev ->
            System.arraycopy(prev, 0, dec, 0, minOf(prev.size, size))
        }
        val ec = if (entry.encryptionConstant == 0L) 0x12345678L else entry.encryptionConstant
        Checksums.writeU32LE(dec, 0x00, ec)
        Checksums.writeU16LE(dec, 0x04, 0) // Sanity
        Checksums.writeU16LE(dec, 0x08, entry.species)
        Checksums.writeU16LE(dec, 0x0A, entry.heldItem)
        Checksums.writeU16LE(dec, 0x0C, entry.tid and 0xFFFF)
        Checksums.writeU16LE(dec, 0x0E, entry.sid and 0xFFFF)
        Checksums.writeU32LE(dec, 0x10, entry.exp and 0xFFFFFFFFL)
        dec[0x14] = (entry.ability and 0xFF).toByte()
        dec[0x15] = (entry.abilityNumber.coerceIn(1, 4) and 0xFF).toByte()

        var pid = entry.pid and 0xFFFFFFFFL
        pid = if (entry.isShiny) {
            PkxCrypto.makeShinyPid(entry.tid and 0xFFFF, entry.sid and 0xFFFF, pid)
        } else {
            PkxCrypto.makeNonShinyPid(entry.tid and 0xFFFF, entry.sid and 0xFFFF, pid)
        }
        Checksums.writeU32LE(dec, 0x18, pid)
        dec[0x1C] = (entry.nature.coerceIn(0, 24) and 0xFF).toByte()

        val oldFlags = dec[0x1D].toInt() and 0x01 // preserve fateful bit
        val genderBits = when (entry.gender) {
            1 -> 0x02
            2 -> 0x04
            else -> 0x00
        }
        dec[0x1D] = (oldFlags or genderBits or ((entry.form and 0x1F) shl 3)).toByte()

        // Unrestricted EVs (0..255 each, NO 510 total cap!)
        for (i in 0 until 6) {
            dec[0x1E + i] = entry.evs[i].coerceIn(0, 255).toByte()
        }
        dec[0x2B] = (entry.pokerusState and 0xFF).toByte()

        // Nickname (fallback to species name if blank)
        val nick = entry.nickname.ifBlank { GameData.speciesName(entry.species) }
        PkxCrypto.writeUtf16(dec, 0x40, 12, nick, 26)

        for (i in 0 until 4) {
            Checksums.writeU16LE(dec, 0x5A + i * 2, entry.moves[i].coerceIn(0, 0xFFFF))
            dec[0x62 + i] = entry.movePps[i].coerceIn(0, 255).toByte()
            dec[0x66 + i] = entry.movePpUps[i].coerceIn(0, 3).toByte()
            Checksums.writeU16LE(dec, 0x6A + i * 2, entry.relearnMoves[i].coerceIn(0, 0xFFFF))
        }

        var iv32 = 0L
        for (i in 0 until 6) {
            iv32 = iv32 or ((entry.ivs[i].coerceIn(0, 31).toLong()) shl (i * 5))
        }
        if (entry.isEgg) iv32 = iv32 or (1L shl 30)
        if (entry.isNicknamed) iv32 = iv32 or (1L shl 31)
        Checksums.writeU32LE(dec, 0x74, iv32)

        val ot = entry.otName.ifBlank { "RED" }
        PkxCrypto.writeUtf16(dec, 0xB0, 12, ot, 26)
        dec[0xCA] = entry.friendship.coerceIn(0, 255).toByte()
        Checksums.writeU16LE(dec, 0xDA, entry.metLocation and 0xFFFF)
        dec[0xDC] = entry.ball.coerceIn(1, 26).toByte()
        val otGenderBit = dec[0xDD].toInt() and 0x80
        dec[0xDD] = (otGenderBit or (entry.metLevel and 0x7F)).toByte()

        if (entry.generation >= 7) {
            var ht = 0
            if (entry.hyperTrained[0]) ht = ht or 0x01
            if (entry.hyperTrained[1]) ht = ht or 0x02
            if (entry.hyperTrained[2]) ht = ht or 0x04
            if (entry.hyperTrained[4]) ht = ht or 0x08
            if (entry.hyperTrained[5]) ht = ht or 0x10
            if (entry.hyperTrained[3]) ht = ht or 0x20
            dec[0xDE] = ht.toByte()
        }
        dec[0xDF] = (entry.version and 0xFF).toByte()
        dec[0xE3] = (entry.language.coerceIn(1, 9) and 0xFF).toByte()

        if (isParty) {
            val calc = GameData.calculateGen67Stats(entry, entry.generation)
            dec[0xEC] = entry.level.coerceIn(1, 100).toByte()
            val hpMax = if (entry.hasPartyStats && entry.statHpMax > 0) entry.statHpMax else calc[0]
            val hpCur = if (entry.hasPartyStats && entry.statHpCurrent > 0) entry.statHpCurrent else hpMax
            Checksums.writeU16LE(dec, 0xF0, hpCur.coerceIn(0, 65535))
            Checksums.writeU16LE(dec, 0xF2, hpMax.coerceIn(1, 65535))
            Checksums.writeU16LE(dec, 0xF4, (if (entry.hasPartyStats && entry.statAtk > 0) entry.statAtk else calc[1]).coerceIn(1, 65535))
            Checksums.writeU16LE(dec, 0xF6, (if (entry.hasPartyStats && entry.statDef > 0) entry.statDef else calc[2]).coerceIn(1, 65535))
            Checksums.writeU16LE(dec, 0xF8, (if (entry.hasPartyStats && entry.statSpe > 0) entry.statSpe else calc[3]).coerceIn(1, 65535))
            Checksums.writeU16LE(dec, 0xFA, (if (entry.hasPartyStats && entry.statSpa > 0) entry.statSpa else calc[4]).coerceIn(1, 65535))
            Checksums.writeU16LE(dec, 0xFC, (if (entry.hasPartyStats && entry.statSpd > 0) entry.statSpd else calc[5]).coerceIn(1, 65535))
        }
        return PkxCrypto.encrypt(dec, isParty)
    }
}
