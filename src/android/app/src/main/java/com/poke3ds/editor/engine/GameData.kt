// Poké3DS - Built-in Universal 3DS Pokémon Save Editor
// Licensed under GPLv2 or any later version (see license.txt)
package com.poke3ds.editor.engine

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.floor

object GameData {
    var species: List<String> = emptyList()
        private set
    var moves: List<String> = emptyList()
        private set
    var movePp: IntArray = IntArray(0)
        private set
    var moveType: IntArray = IntArray(0)
        private set
    var abilities: List<String> = emptyList()
        private set
    var abilityDescriptions: Map<Int, String> = emptyMap()
        private set
    var items: List<String> = emptyList()
        private set
    var natures: List<String> = emptyList()
        private set
    var balls: List<String> = emptyList()
        private set
    var types: List<String> = emptyList()
        private set
    var baseStats6: List<IntArray> = emptyList()
        private set
    var baseStats7: List<IntArray> = emptyList()
        private set
    var gen1IntToDex: IntArray = IntArray(256)
        private set
    var gen1DexToInt: IntArray = IntArray(152)
        private set

    private var loaded = false

    fun isLoaded(): Boolean = loaded

    fun loadFromJson(jsonText: String) {
        if (loaded) return
        val root = Json.parseToJsonElement(jsonText).jsonObject
        species = root["species"]!!.jsonArray.map { it.jsonPrimitive.content }
        moves = root["moves"]!!.jsonArray.map { it.jsonPrimitive.content }
        movePp = root["movePP"]!!.jsonArray.map { it.jsonPrimitive.int }.toIntArray()
        moveType = root["moveType"]!!.jsonArray.map { it.jsonPrimitive.int }.toIntArray()
        abilities = root["abilities"]!!.jsonArray.map { it.jsonPrimitive.content }
        val descObj = root["abilityDescriptions"]?.jsonObject
        abilityDescriptions = descObj?.entries?.associate { (k, v) ->
            (k.toIntOrNull() ?: 0) to v.jsonPrimitive.content
        } ?: emptyMap()
        items = root["items"]!!.jsonArray.map { it.jsonPrimitive.content }
        natures = root["natures"]!!.jsonArray.map { it.jsonPrimitive.content }
        balls = root["balls"]!!.jsonArray.map { it.jsonPrimitive.content }
        types = root["types"]!!.jsonArray.map { it.jsonPrimitive.content }
        baseStats6 = parseStatsArray(root["baseStats6"]!!.jsonArray)
        baseStats7 = parseStatsArray(root["baseStats7"]!!.jsonArray)
        gen1IntToDex = root["gen1IntToDex"]!!.jsonArray.map { it.jsonPrimitive.int }.toIntArray()
        gen1DexToInt = root["gen1DexToInt"]!!.jsonArray.map { it.jsonPrimitive.int }.toIntArray()
        loaded = true
    }

    private fun parseStatsArray(arr: JsonArray): List<IntArray> =
        arr.map { row -> row.jsonArray.map { it.jsonPrimitive.int }.toIntArray() }

    fun speciesName(id: Int): String =
        species.getOrNull(id)?.takeIf { it.isNotBlank() } ?: if (id == 0) "(Empty)" else "Pokémon #$id"

    fun moveName(id: Int): String =
        moves.getOrNull(id)?.takeIf { it.isNotBlank() } ?: if (id == 0) "—" else "Move #$id"

    fun getMoveBasePp(id: Int): Int = movePp.getOrNull(id) ?: 10

    fun abilityName(id: Int): String =
        abilities.getOrNull(id)?.takeIf { it.isNotBlank() } ?: if (id == 0) "(None)" else "Ability #$id"

    fun abilityDescription(id: Int): String =
        abilityDescriptions[id] ?: "No description available."

    fun itemName(id: Int): String =
        items.getOrNull(id)?.takeIf { it.isNotBlank() } ?: if (id == 0) "(None)" else "Item #$id"

    fun natureName(id: Int): String {
        val base = natures.getOrNull(id) ?: "Nature #$id"
        val hint = natureStatHint(id)
        return if (hint.isEmpty()) base else "$base ($hint)"
    }

    fun natureStatHint(id: Int): String {
        val labels = arrayOf("Atk", "Def", "Spe", "SpA", "SpD")
        val up = id / 5
        val down = id % 5
        if (up !in 0..4 || down !in 0..4 || up == down) return "Neutral"
        return "+${labels[up]}, -${labels[down]}"
    }

    fun ballName(id: Int): String =
        balls.getOrNull(id)?.takeIf { it.isNotBlank() } ?: "Ball #$id"

    fun getBaseStats(speciesId: Int, gen: Int): IntArray {
        val table = if (gen >= 7) baseStats7 else baseStats6
        return table.getOrNull(speciesId) ?: intArrayOf(60, 60, 60, 60, 60, 60, 0, 0, 0, 0, 0, 0, 127)
    }

    fun getSpeciesAbilities(speciesId: Int, gen: Int): IntArray {
        val st = getBaseStats(speciesId, gen)
        return intArrayOf(st[8], st[9], st[10])
    }

    fun getExpGrowth(speciesId: Int, gen: Int): Int = getBaseStats(speciesId, gen)[11]

    /**
     * Exact EXP-for-level calculation matching mainline Pokémon growth curves:
     * 0=Medium Fast, 1=Erratic, 2=Fluctuating, 3=Medium Slow, 4=Fast, 5=Slow
     */
    fun expForLevel(level: Int, growth: Int): Long {
        val n = level.coerceIn(1, 100).toLong()
        if (n <= 1L) return 0L
        return when (growth) {
            0 -> n * n * n
            1 -> when {
                n <= 50L -> (n * n * n * (100L - n)) / 50L
                n <= 68L -> (n * n * n * (150L - n)) / 100L
                n <= 98L -> (n * n * n * ((1911L - 10L * n) / 3L)) / 500L
                else -> (n * n * n * (160L - n)) / 100L
            }
            2 -> {
                val nd = n.toDouble()
                val res = when {
                    n <= 15L -> nd * nd * nd * (floor((nd + 1.0) / 3.0) + 24.0) / 50.0
                    n <= 36L -> nd * nd * nd * (nd + 14.0) / 50.0
                    else -> nd * nd * nd * (floor(nd / 2.0) + 32.0) / 50.0
                }
                res.toLong()
            }
            3 -> ((6L * n * n * n) / 5L - 15L * n * n + 100L * n - 140L).coerceAtLeast(0L)
            4 -> (4L * n * n * n) / 5L
            5 -> (5L * n * n * n) / 4L
            else -> n * n * n
        }
    }

    fun levelFromExp(exp: Long, growth: Int): Int {
        for (lv in 100 downTo 1) {
            if (exp >= expForLevel(lv, growth)) return lv
        }
        return 1
    }

    /**
     * Standard Gen 3-9 live stat calculation (supports unrestricted EVs up to 255!).
     * Returns [hp, atk, def, spe, spa, spd].
     */
    fun calculateGen67Stats(entry: PokemonEntry, gen: Int): IntArray {
        val bs = getBaseStats(entry.species, gen)
        val lv = entry.level.coerceIn(1, 100)
        // Shedinja special case
        val hp = if (entry.species == 292) 1 else {
            ((2 * bs[0] + entry.ivs[0] + entry.evs[0] / 4) * lv) / 100 + lv + 10
        }
        val upStat = entry.nature / 5 // 0=Atk,1=Def,2=Spe,3=SpA,4=SpD
        val downStat = entry.nature % 5
        val out = IntArray(6)
        out[0] = hp.coerceIn(1, 65535)
        val baseIndices = intArrayOf(1, 2, 3, 4, 5) // Atk, Def, Spe, SpA, SpD
        for (i in 0 until 5) {
            val idx = baseIndices[i]
            val raw = ((2 * bs[idx] + entry.ivs[idx] + entry.evs[idx] / 4) * lv) / 100 + 5
            val mult = when {
                upStat == downStat -> 1.0
                upStat == i -> 1.1
                downStat == i -> 0.9
                else -> 1.0
            }
            out[idx] = floor(raw * mult).toInt().coerceIn(1, 65535)
        }
        return out
    }

    /**
     * Gen 1/2 stat calculation using DVs (0..15) and Stat Exp (0..65535).
     */
    fun calculateGen12Stats(entry: PokemonEntry): IntArray {
        val bs = getBaseStats(entry.species, 6)
        val lv = entry.level.coerceIn(1, 100)
        fun evTerm(statExp: Int): Int =
            (kotlin.math.ceil(kotlin.math.sqrt(statExp.coerceIn(0, 65535).toDouble())) / 4.0).toInt()
        val out = IntArray(6)
        out[0] = ((((bs[0] + entry.ivs[0]) * 2 + evTerm(entry.evs[0])) * lv) / 100 + lv + 10).coerceIn(1, 65535)
        for (i in 1..5) {
            out[i] = ((((bs[i] + entry.ivs[i]) * 2 + evTerm(entry.evs[i])) * lv) / 100 + 5).coerceIn(1, 65535)
        }
        return out
    }
}
