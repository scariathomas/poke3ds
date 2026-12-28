// Poké3DS - Built-in Universal 3DS Pokémon Save Editor
// Licensed under GPLv2 or any later version (see license.txt)
package com.poke3ds.editor.engine

data class PokemonEntry(
    var isEmpty: Boolean = true,
    var generation: Int = 6,
    var species: Int = 0,
    var form: Int = 0,
    var nickname: String = "",
    var isNicknamed: Boolean = false,
    var otName: String = "",
    var tid: Int = 0,
    var sid: Int = 0,
    var level: Int = 1,
    var exp: Long = 0,
    var nature: Int = 0,
    var ability: Int = 0,
    var abilityNumber: Int = 1,
    var heldItem: Int = 0,
    var ball: Int = 4, // Poké Ball
    var gender: Int = 0, // 0=M, 1=F, 2=Genderless
    var isEgg: Boolean = false,
    var isShiny: Boolean = false,
    var encryptionConstant: Long = 0x12345678L,
    var pid: Long = 0x12345678L,
    var friendship: Int = 70,
    var language: Int = 2, // English
    var version: Int = 24,
    var metLevel: Int = 5,
    var metLocation: Int = 0,
    var pokerusState: Int = 0,
    var moves: IntArray = IntArray(4),
    var movePps: IntArray = IntArray(4),
    var movePpUps: IntArray = IntArray(4),
    var relearnMoves: IntArray = IntArray(4),
    // IVs (0..31 for Gen 6/7, 0..15 DVs for Gen 1/2)
    var ivs: IntArray = IntArray(6) { 31 }, // HP, Atk, Def, Spe, SpA, SpD
    // EVs (0..255 unrestricted for Gen 6/7, 0..65535 Stat Exp for Gen 1/2)
    var evs: IntArray = IntArray(6),
    // Hyper Training flags (Gen 7)
    var hyperTrained: BooleanArray = BooleanArray(6),
    // Live party stats (HP_CUR, HP_MAX, ATK, DEF, SPE, SPA, SPD)
    var statHpCurrent: Int = 0,
    var statHpMax: Int = 0,
    var statAtk: Int = 0,
    var statDef: Int = 0,
    var statSpe: Int = 0,
    var statSpa: Int = 0,
    var statSpd: Int = 0,
    var hasPartyStats: Boolean = false,
    // Raw preserved bytes so untouched fields (ribbons, memories, seals, contest stats, etc.) stay 100% intact!
    var rawDecrypted: ByteArray? = null
) {
    fun copyEntry(): PokemonEntry = copy(
        moves = moves.copyOf(),
        movePps = movePps.copyOf(),
        movePpUps = movePpUps.copyOf(),
        relearnMoves = relearnMoves.copyOf(),
        ivs = ivs.copyOf(),
        evs = evs.copyOf(),
        hyperTrained = hyperTrained.copyOf(),
        rawDecrypted = rawDecrypted?.copyOf()
    )
}

data class BagItem(
    var itemId: Int,
    var count: Int,
    var isNew: Boolean = false
)

data class BagPocket(
    val name: String,
    val capacity: Int,
    val maxCount: Int,
    val items: MutableList<BagItem>,
    val validItemIds: List<Int> = emptyList()
)

data class TrainerData(
    var name: String = "RED",
    var tid: Int = 0,
    var sid: Int = 0,
    var gender: Int = 0, // 0=Boy, 1=Girl
    var money: Int = 0,
    var bp: Int = 0,
    var badgesOrStamps: Int = 0,
    var maxBadgesBits: Int = 8,
    var playedHours: Int = 0,
    var playedMinutes: Int = 0,
    var playedSeconds: Int = 0,
    var language: Int = 2,
    var currentBox: Int = 0
) {
    val g7Tid: Int get() = (((tid and 0xFFFF) or ((sid and 0xFFFF) shl 16)).toLong() and 0xFFFFFFFFL).rem(1_000_000L).toInt()
}

data class DiffEntry(val offset: Int, val oldByte: Int, val newByte: Int)
data class ScanHit(val offset: Int, val valueLabel: String)

interface PokemonSave {
    val format: SaveFormat
    val data: ByteArray
    val isChecksumValid: Boolean
    val boxCount: Int
    val boxSlotCount: Int
    val partyMaxSize: Int
    val generation: Int
    val supportsFullEditor: Boolean
    val notes: String

    var trainer: TrainerData
    val pockets: List<BagPocket>

    fun getParty(): List<PokemonEntry>
    fun setPartySlot(index: Int, entry: PokemonEntry)
    fun getBox(boxIndex: Int): List<PokemonEntry>
    fun setBoxSlot(boxIndex: Int, slotIndex: Int, entry: PokemonEntry)
    fun unlockAllPokedex()
    fun exportPokemonBytes(entry: PokemonEntry, isParty: Boolean): ByteArray
    fun importPokemonBytes(raw: ByteArray): PokemonEntry
    fun recalculateChecksums()
    fun toFinalBytes(): ByteArray
}
