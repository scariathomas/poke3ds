// Poké3DS - Live Trade Evolution Engine (Gen 1, Gen 2, Gen 6, Gen 7 & ROM hacks)
// Licensed under GPLv2 or any later version (see license.txt)
package com.poke3ds.editor.engine

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class TradeEvoRule(
    val species: Int,
    val toSpecies: Int,
    val toForm: Int,
    val keepForm: Boolean,
    val method: String,
    val requiredItem: Int,
    val requiredItemName: String
)

data class LivePartySlotCandidate(
    val slotIndex: Int,
    val generation: Int,
    val entry: PokemonEntry,
    val rules: List<TradeEvoRule>,
    val originalBytes: ByteArray
)

object TradeEvolutionEngine {
    private val rulesByGen = mutableMapOf<Int, Map<Int, List<TradeEvoRule>>>()
    private var loaded = false

    fun isLoaded(): Boolean = loaded

    fun loadFromJson(jsonText: String) {
        if (loaded) return
        val root = Json.parseToJsonElement(jsonText).jsonObject
        root.entries.forEach { (genStr, arrElem) ->
            val gen = genStr.toIntOrNull() ?: return@forEach
            val grouped = mutableMapOf<Int, MutableList<TradeEvoRule>>()
            arrElem.jsonArray.forEach { itemElem ->
                val obj = itemElem.jsonObject
                val rule = TradeEvoRule(
                    species = obj["species"]!!.jsonPrimitive.int,
                    toSpecies = obj["toSpecies"]!!.jsonPrimitive.int,
                    toForm = obj["toForm"]!!.jsonPrimitive.int,
                    keepForm = obj["keepForm"]!!.jsonPrimitive.boolean,
                    method = obj["method"]!!.jsonPrimitive.content,
                    requiredItem = obj["requiredItem"]!!.jsonPrimitive.int,
                    requiredItemName = obj["requiredItemName"]!!.jsonPrimitive.content
                )
                grouped.getOrPut(rule.species) { mutableListOf() }.add(rule)
            }
            rulesByGen[gen] = grouped
        }
        loaded = true
    }

    fun getRulesFor(species: Int, gen: Int): List<TradeEvoRule> {
        val table = rulesByGen[gen] ?: rulesByGen[7] ?: return emptyList()
        return table[species].orEmpty()
    }

    fun hasRequiredItem(entry: PokemonEntry, rule: TradeEvoRule): Boolean {
        return rule.requiredItem <= 0 || entry.heldItem == rule.requiredItem
    }

    /**
     * Evolves a PokemonEntry according to a trade evolution rule:
     * - Updates species & form (preserving regional/size form when keepForm=true)
     * - Updates un-nicknamed nickname to the new species name (preserves custom nicknames!)
     * - Consumes held evolution item if held and consumeItem=true
     * - Maps standard ability slot 1/2/H to evolved species (preserves custom unrestricted abilities!)
     * - Recalculates live party stats while keeping HP ratio
     */
    fun evolvePokemonEntry(
        original: PokemonEntry,
        rule: TradeEvoRule,
        gen: Int,
        consumeItem: Boolean = true
    ): PokemonEntry {
        val oldSpecies = original.species
        val oldSpeciesName = GameData.speciesName(oldSpecies)
        val newSpeciesName = GameData.speciesName(rule.toSpecies)

        val evolved = original.copyEntry()
        val oldMaxHp = original.statHpMax.coerceAtLeast(1)
        val oldCurHp = original.statHpCurrent.coerceIn(0, oldMaxHp)

        evolved.species = rule.toSpecies
        if (!rule.keepForm) {
            evolved.form = rule.toForm
        }
        if (!evolved.isNicknamed || evolved.nickname.isBlank() || evolved.nickname.equals(oldSpeciesName, ignoreCase = true)) {
            evolved.nickname = newSpeciesName
            evolved.isNicknamed = false
        }
        if (consumeItem && rule.requiredItem > 0 && evolved.heldItem == rule.requiredItem) {
            evolved.heldItem = 0
        }

        if (gen >= 6) {
            val oldAbilities = GameData.getSpeciesAbilities(oldSpecies, gen)
            val newAbilities = GameData.getSpeciesAbilities(rule.toSpecies, gen)
            val isStandardAbility = oldAbilities.any { it > 0 && it == original.ability }
            if (isStandardAbility) {
                val slotIdx = when (original.abilityNumber) {
                    2 -> 1
                    4 -> 2
                    else -> 0
                }
                val mapped = newAbilities.getOrNull(slotIdx)?.takeIf { it > 0 }
                    ?: newAbilities.firstOrNull { it > 0 }
                    ?: original.ability
                evolved.ability = mapped
            }
            // Note: keep EXP/level untouched, recalculate real live stats preserving HP ratio!
            val newStats = GameData.calculateGen67Stats(evolved, gen)
            evolved.hasPartyStats = true
            evolved.statHpMax = newStats[0]
            evolved.statHpCurrent = if (oldCurHp == 0) 0 else {
                ((oldCurHp.toLong() * newStats[0]) / oldMaxHp).toInt().coerceIn(1, newStats[0])
            }
            evolved.statAtk = newStats[1]
            evolved.statDef = newStats[2]
            evolved.statSpe = newStats[3]
            evolved.statSpa = newStats[4]
            evolved.statSpd = newStats[5]
        } else {
            val newStats = GameData.calculateGen12Stats(evolved)
            evolved.hasPartyStats = true
            evolved.statHpMax = newStats[0]
            evolved.statHpCurrent = if (oldCurHp == 0) 0 else {
                ((oldCurHp.toLong() * newStats[0]) / oldMaxHp).toInt().coerceIn(1, newStats[0])
            }
            evolved.statAtk = newStats[1]
            evolved.statDef = newStats[2]
            evolved.statSpe = newStats[3]
            evolved.statSpa = newStats[4]
            evolved.statSpd = newStats[5]
        }
        return evolved
    }

    // ==================== Gen 1/2 VC Live WRAM Party Patchers ====================
    const val GEN1_PARTY_BLOCK_SIZE = 8 + 6 * 44 + 6 * 11 + 6 * 11 // 404 bytes
    const val GEN2_PARTY_BLOCK_SIZE = 8 + 6 * 48 + 6 * 11 + 6 * 11 // 428 bytes

    fun decodeGen1WramParty(wram: ByteArray): List<LivePartySlotCandidate> {
        if (wram.size < GEN1_PARTY_BLOCK_SIZE) return emptyList()
        val count = (wram[0].toInt() and 0xFF).coerceIn(0, 6)
        val out = mutableListOf<LivePartySlotCandidate>()
        for (i in 0 until count) {
            val off = 8 + i * 44
            val intSp = wram[off].toInt() and 0xFF
            val dex = GameData.gen1IntToDex.getOrNull(intSp) ?: 0
            if (dex <= 0) continue
            val rules = getRulesFor(dex, 1)
            val nickOff = 8 + 6 * 44 + 6 * 11 + i * 11
            val entry = PokemonEntry(
                isEmpty = false,
                generation = 1,
                species = dex,
                nickname = PkxCrypto.readGen12String(wram, nickOff, 11),
                isNicknamed = false,
                level = (wram[off + 0x21].toInt() and 0xFF).coerceIn(1, 100),
                statHpCurrent = Checksums.readU16BE(wram, off + 0x01),
                statHpMax = Checksums.readU16BE(wram, off + 0x22),
                statAtk = Checksums.readU16BE(wram, off + 0x24),
                statDef = Checksums.readU16BE(wram, off + 0x26),
                statSpe = Checksums.readU16BE(wram, off + 0x28),
                statSpa = Checksums.readU16BE(wram, off + 0x2A),
                statSpd = Checksums.readU16BE(wram, off + 0x2A),
                hasPartyStats = true,
                ivs = intArrayOf(
                    0,
                    (wram[off + 0x1B].toInt() ushr 4) and 0xF,
                    wram[off + 0x1B].toInt() and 0xF,
                    (wram[off + 0x1C].toInt() ushr 4) and 0xF,
                    wram[off + 0x1C].toInt() and 0xF,
                    wram[off + 0x1C].toInt() and 0xF
                ),
                evs = intArrayOf(
                    Checksums.readU16BE(wram, off + 0x11),
                    Checksums.readU16BE(wram, off + 0x13),
                    Checksums.readU16BE(wram, off + 0x15),
                    Checksums.readU16BE(wram, off + 0x17),
                    Checksums.readU16BE(wram, off + 0x19),
                    Checksums.readU16BE(wram, off + 0x19)
                )
            )
            // Compute HP DV from Atk/Def/Spe/Spc LSBs
            entry.ivs[0] = ((entry.ivs[1] and 1) shl 3) or ((entry.ivs[2] and 1) shl 2) or
                ((entry.ivs[3] and 1) shl 1) or (entry.ivs[4] and 1)
            val oldName = GameData.speciesName(dex)
            entry.isNicknamed = entry.nickname.isNotBlank() && !entry.nickname.equals(oldName, ignoreCase = true)
            out.add(LivePartySlotCandidate(i, 1, entry, rules, wram.copyOfRange(off, off + 44)))
        }
        return out
    }

    fun applyGen1WramEvolution(wram: ByteArray, slotIndex: Int, evolved: PokemonEntry): Boolean {
        if (wram.size < GEN1_PARTY_BLOCK_SIZE || slotIndex !in 0..5) return false
        val newInt = GameData.gen1DexToInt.getOrNull(evolved.species) ?: return false
        if (newInt <= 0) return false
        wram[1 + slotIndex] = newInt.toByte()
        val off = 8 + slotIndex * 44
        wram[off] = newInt.toByte()
        Checksums.writeU16BE(wram, off + 0x01, evolved.statHpCurrent.coerceIn(0, 999))
        Checksums.writeU16BE(wram, off + 0x22, evolved.statHpMax.coerceIn(1, 999))
        Checksums.writeU16BE(wram, off + 0x24, evolved.statAtk.coerceIn(1, 999))
        Checksums.writeU16BE(wram, off + 0x26, evolved.statDef.coerceIn(1, 999))
        Checksums.writeU16BE(wram, off + 0x28, evolved.statSpe.coerceIn(1, 999))
        Checksums.writeU16BE(wram, off + 0x2A, evolved.statSpa.coerceIn(1, 999))
        if (!evolved.isNicknamed) {
            val nickOff = 8 + 6 * 44 + 6 * 11 + slotIndex * 11
            PkxCrypto.writeGen12String(wram, nickOff, 11, evolved.nickname.uppercase(), 10)
        }
        return true
    }

    fun decodeGen2WramParty(wram: ByteArray): List<LivePartySlotCandidate> {
        if (wram.size < GEN2_PARTY_BLOCK_SIZE) return emptyList()
        val count = (wram[0].toInt() and 0xFF).coerceIn(0, 6)
        val out = mutableListOf<LivePartySlotCandidate>()
        for (i in 0 until count) {
            val off = 8 + i * 48
            val sp = wram[off].toInt() and 0xFF
            if (sp !in 1..251) continue
            val rules = getRulesFor(sp, 2)
            val nickOff = 8 + 6 * 48 + 6 * 11 + i * 11
            val entry = PokemonEntry(
                isEmpty = false,
                generation = 2,
                species = sp,
                heldItem = wram[off + 1].toInt() and 0xFF,
                nickname = PkxCrypto.readGen12String(wram, nickOff, 11),
                level = (wram[off + 0x1F].toInt() and 0xFF).coerceIn(1, 100),
                statHpCurrent = Checksums.readU16BE(wram, off + 0x22),
                statHpMax = Checksums.readU16BE(wram, off + 0x24),
                statAtk = Checksums.readU16BE(wram, off + 0x26),
                statDef = Checksums.readU16BE(wram, off + 0x28),
                statSpe = Checksums.readU16BE(wram, off + 0x2A),
                statSpa = Checksums.readU16BE(wram, off + 0x2C),
                statSpd = Checksums.readU16BE(wram, off + 0x2E),
                hasPartyStats = true,
                ivs = intArrayOf(
                    0,
                    (wram[off + 0x15].toInt() ushr 4) and 0xF,
                    wram[off + 0x15].toInt() and 0xF,
                    (wram[off + 0x16].toInt() ushr 4) and 0xF,
                    wram[off + 0x16].toInt() and 0xF,
                    wram[off + 0x16].toInt() and 0xF
                ),
                evs = intArrayOf(
                    Checksums.readU16BE(wram, off + 0x0B),
                    Checksums.readU16BE(wram, off + 0x0D),
                    Checksums.readU16BE(wram, off + 0x0F),
                    Checksums.readU16BE(wram, off + 0x11),
                    Checksums.readU16BE(wram, off + 0x13),
                    Checksums.readU16BE(wram, off + 0x13)
                )
            )
            entry.ivs[0] = ((entry.ivs[1] and 1) shl 3) or ((entry.ivs[2] and 1) shl 2) or
                ((entry.ivs[3] and 1) shl 1) or (entry.ivs[4] and 1)
            val oldName = GameData.speciesName(sp)
            entry.isNicknamed = entry.nickname.isNotBlank() && !entry.nickname.equals(oldName, ignoreCase = true)
            out.add(LivePartySlotCandidate(i, 2, entry, rules, wram.copyOfRange(off, off + 48)))
        }
        return out
    }

    fun applyGen2WramEvolution(wram: ByteArray, slotIndex: Int, evolved: PokemonEntry): Boolean {
        if (wram.size < GEN2_PARTY_BLOCK_SIZE || slotIndex !in 0..5) return false
        if (evolved.species !in 1..251) return false
        wram[1 + slotIndex] = evolved.species.toByte()
        val off = 8 + slotIndex * 48
        wram[off] = evolved.species.toByte()
        wram[off + 1] = (evolved.heldItem and 0xFF).toByte()
        Checksums.writeU16BE(wram, off + 0x22, evolved.statHpCurrent.coerceIn(0, 999))
        Checksums.writeU16BE(wram, off + 0x24, evolved.statHpMax.coerceIn(1, 999))
        Checksums.writeU16BE(wram, off + 0x26, evolved.statAtk.coerceIn(1, 999))
        Checksums.writeU16BE(wram, off + 0x28, evolved.statDef.coerceIn(1, 999))
        Checksums.writeU16BE(wram, off + 0x2A, evolved.statSpe.coerceIn(1, 999))
        Checksums.writeU16BE(wram, off + 0x2C, evolved.statSpa.coerceIn(1, 999))
        Checksums.writeU16BE(wram, off + 0x2E, evolved.statSpd.coerceIn(1, 999))
        if (!evolved.isNicknamed) {
            val nickOff = 8 + 6 * 48 + 6 * 11 + slotIndex * 11
            PkxCrypto.writeGen12String(wram, nickOff, 11, evolved.nickname.uppercase(), 10)
        }
        return true
    }
}
