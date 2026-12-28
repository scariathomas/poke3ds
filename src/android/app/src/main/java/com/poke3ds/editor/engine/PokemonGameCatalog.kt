// Poké3DS - Built-in Universal 3DS Pokémon Save Editor
// Licensed under GPLv2 or any later version (see license.txt)
package com.poke3ds.editor.engine

enum class SaveFormat(val displayName: String, val badge: String, val isMainline: Boolean) {
    GEN6_XY("Pokémon X / Y", "GEN 6", true),
    GEN6_ORAS("Pokémon Omega Ruby / Alpha Sapphire", "GEN 6", true),
    GEN7_SM("Pokémon Sun / Moon", "GEN 7", true),
    GEN7_USUM("Pokémon Ultra Sun / Ultra Moon", "GEN 7", true),
    VC_GEN1("Virtual Console Gen 1 (Red/Blue/Yellow)", "VC G1", true),
    VC_GEN2_GS("Virtual Console Gen 2 (Gold/Silver)", "VC G2", true),
    VC_GEN2_C("Virtual Console Gen 2 (Crystal)", "VC G2", true),
    UNIVERSAL("Universal / Spinoff Save", "RAW+", false),
}

data class PokemonGameEntry(
    val titleIdHex: String,
    val name: String,
    val badge: String,
    val defaultFormat: SaveFormat,
    val saveFileName: String = "main",
    val notes: String = ""
)

object PokemonGameCatalog {
    private val entries: List<PokemonGameEntry> = listOf(
        // === Gen 6 Mainline ===
        PokemonGameEntry("0004000000055D00", "Pokémon X", "GEN 6", SaveFormat.GEN6_XY, "main"),
        PokemonGameEntry("0004000000055E00", "Pokémon Y", "GEN 6", SaveFormat.GEN6_XY, "main"),
        PokemonGameEntry("000400000011C400", "Pokémon Omega Ruby", "GEN 6", SaveFormat.GEN6_ORAS, "main"),
        PokemonGameEntry("000400000011C500", "Pokémon Alpha Sapphire", "GEN 6", SaveFormat.GEN6_ORAS, "main"),
        // Special Demos
        PokemonGameEntry("0004000000143A00", "Pokémon OR/AS Special Demo", "DEMO", SaveFormat.UNIVERSAL, "main"),

        // === Gen 7 Mainline ===
        PokemonGameEntry("0004000000164800", "Pokémon Sun", "GEN 7", SaveFormat.GEN7_SM, "main"),
        PokemonGameEntry("0004000000175E00", "Pokémon Moon", "GEN 7", SaveFormat.GEN7_SM, "main"),
        PokemonGameEntry("00040000001B5000", "Pokémon Ultra Sun", "GEN 7", SaveFormat.GEN7_USUM, "main"),
        PokemonGameEntry("00040000001B5100", "Pokémon Ultra Moon", "GEN 7", SaveFormat.GEN7_USUM, "main"),
        PokemonGameEntry("00040000001A7100", "Pokémon Sun/Moon Special Demo", "DEMO", SaveFormat.UNIVERSAL, "main"),

        // === Virtual Console Gen 1 (all regional ranges) ===
        PokemonGameEntry("0004000000170C00", "Pokémon Red (VC JPN)", "VC G1", SaveFormat.VC_GEN1, "sav.dat"),
        PokemonGameEntry("0004000000170D00", "Pokémon Green (VC JPN)", "VC G1", SaveFormat.VC_GEN1, "sav.dat"),
        PokemonGameEntry("0004000000170E00", "Pokémon Blue (VC JPN)", "VC G1", SaveFormat.VC_GEN1, "sav.dat"),
        PokemonGameEntry("0004000000170F00", "Pokémon Yellow (VC JPN)", "VC G1", SaveFormat.VC_GEN1, "sav.dat"),
        PokemonGameEntry("0004000000171000", "Pokémon Red (VC ENG)", "VC G1", SaveFormat.VC_GEN1, "sav.dat"),
        PokemonGameEntry("0004000000171100", "Pokémon Blue (VC ENG)", "VC G1", SaveFormat.VC_GEN1, "sav.dat"),
        PokemonGameEntry("0004000000171200", "Pokémon Yellow (VC ENG)", "VC G1", SaveFormat.VC_GEN1, "sav.dat"),
        PokemonGameEntry("0004000000171300", "Pokémon Red (VC FRA)", "VC G1", SaveFormat.VC_GEN1, "sav.dat"),
        PokemonGameEntry("0004000000171400", "Pokémon Blue (VC FRA)", "VC G1", SaveFormat.VC_GEN1, "sav.dat"),
        PokemonGameEntry("0004000000171500", "Pokémon Yellow (VC FRA)", "VC G1", SaveFormat.VC_GEN1, "sav.dat"),
        PokemonGameEntry("0004000000171600", "Pokémon Red (VC DEU)", "VC G1", SaveFormat.VC_GEN1, "sav.dat"),
        PokemonGameEntry("0004000000171700", "Pokémon Blue (VC DEU)", "VC G1", SaveFormat.VC_GEN1, "sav.dat"),
        PokemonGameEntry("0004000000171800", "Pokémon Yellow (VC DEU)", "VC G1", SaveFormat.VC_GEN1, "sav.dat"),
        PokemonGameEntry("0004000000171900", "Pokémon Red (VC ESP)", "VC G1", SaveFormat.VC_GEN1, "sav.dat"),
        PokemonGameEntry("0004000000171A00", "Pokémon Blue (VC ESP)", "VC G1", SaveFormat.VC_GEN1, "sav.dat"),
        PokemonGameEntry("0004000000171B00", "Pokémon Yellow (VC ESP)", "VC G1", SaveFormat.VC_GEN1, "sav.dat"),
        PokemonGameEntry("0004000000171C00", "Pokémon Red (VC ITA)", "VC G1", SaveFormat.VC_GEN1, "sav.dat"),
        PokemonGameEntry("0004000000171D00", "Pokémon Blue (VC ITA)", "VC G1", SaveFormat.VC_GEN1, "sav.dat"),
        PokemonGameEntry("0004000000171E00", "Pokémon Yellow (VC ITA)", "VC G1", SaveFormat.VC_GEN1, "sav.dat"),

        // === Virtual Console Gen 2 ===
        PokemonGameEntry("00040000001B5300", "Pokémon Silver (VC ENG)", "VC G2", SaveFormat.VC_GEN2_GS, "sav.dat"),
        PokemonGameEntry("00040000001B5400", "Pokémon Gold (VC ENG)", "VC G2", SaveFormat.VC_GEN2_GS, "sav.dat"),
        PokemonGameEntry("0004000000172500", "Pokémon Gold (VC JPN)", "VC G2", SaveFormat.VC_GEN2_GS, "sav.dat"),
        PokemonGameEntry("0004000000172600", "Pokémon Silver (VC JPN)", "VC G2", SaveFormat.VC_GEN2_GS, "sav.dat"),
        PokemonGameEntry("00040000001D7D00", "Pokémon Crystal (VC ENG)", "VC G2", SaveFormat.VC_GEN2_C, "sav.dat"),
        PokemonGameEntry("0004000000172700", "Pokémon Crystal (VC JPN)", "VC G2", SaveFormat.VC_GEN2_C, "sav.dat"),

        // === 3DS Pokémon Spinoffs & Apps ===
        PokemonGameEntry("0004000000066C00", "Pokémon Rumble Blast (USA)", "SPINOFF", SaveFormat.UNIVERSAL, "savedata.bin", "Use Scanner / Two-Save Diff to edit money & collection"),
        PokemonGameEntry("0004000000066D00", "Super Pokémon Rumble (EUR)", "SPINOFF", SaveFormat.UNIVERSAL, "savedata.bin"),
        PokemonGameEntry("0004000000066B00", "Super Pokémon Scramble (JPN)", "SPINOFF", SaveFormat.UNIVERSAL, "savedata.bin"),
        PokemonGameEntry("00040000000BA800", "PMD: Gates to Infinity (USA)", "SPINOFF", SaveFormat.UNIVERSAL, "savedata.bin"),
        PokemonGameEntry("00040000000BA900", "PMD: Gates to Infinity (EUR)", "SPINOFF", SaveFormat.UNIVERSAL, "savedata.bin"),
        PokemonGameEntry("0004000000174600", "Pokémon Super Mystery Dungeon (USA)", "SPINOFF", SaveFormat.UNIVERSAL, "savedata.bin"),
        PokemonGameEntry("0004000000174400", "Pokémon Super Mystery Dungeon (EUR)", "SPINOFF", SaveFormat.UNIVERSAL, "savedata.bin"),
        PokemonGameEntry("0004000000164600", "Pokémon Rumble World", "SPINOFF", SaveFormat.UNIVERSAL, "savedata.bin", "Supports Poké Diamonds / P-Money scanning & diffing"),
        PokemonGameEntry("0004000000141000", "Pokémon Shuffle", "SPINOFF", SaveFormat.UNIVERSAL, "savedata.bin", "Supports coins/hearts/gems scanning & diffing"),
        PokemonGameEntry("000400000017C100", "Pokémon Picross", "SPINOFF", SaveFormat.UNIVERSAL, "savedata.bin", "Supports Picrites scanning & diffing"),
        PokemonGameEntry("000400000011C600", "Pokémon Battle Trozei", "SPINOFF", SaveFormat.UNIVERSAL, "savedata.bin"),
        PokemonGameEntry("00040000001C1E00", "Detective Pikachu", "SPINOFF", SaveFormat.UNIVERSAL, "savedata.bin"),
        PokemonGameEntry("00040000000AE100", "Pokémon Dream Radar", "APP", SaveFormat.UNIVERSAL, "savedata.bin"),
        PokemonGameEntry("00040000000C9B00", "Pokémon Bank", "APP", SaveFormat.UNIVERSAL, "savedata.bin"),
        PokemonGameEntry("00040000000C9C00", "Poké Transporter", "APP", SaveFormat.UNIVERSAL, "savedata.bin"),
        PokemonGameEntry("000400000010D100", "Pokémon Art Academy (USA)", "SPINOFF", SaveFormat.UNIVERSAL, "savedata.bin"),
        PokemonGameEntry("000400000010D200", "Pokémon Art Academy (EUR)", "SPINOFF", SaveFormat.UNIVERSAL, "savedata.bin"),
        PokemonGameEntry("0004000000037000", "Pokédex 3D", "APP", SaveFormat.UNIVERSAL, "savedata.bin"),
        PokemonGameEntry("00040000000A3500", "Pokédex 3D Pro", "APP", SaveFormat.UNIVERSAL, "savedata.bin"),
    )

    private val byTitleId: Map<String, PokemonGameEntry> =
        entries.associateBy { it.titleIdHex.uppercase() }

    fun findByTitleId(titleId: Long): PokemonGameEntry? {
        if (titleId == 0L) return null
        val hex = String.format("%016X", titleId)
        return byTitleId[hex]
    }

    fun findByTitleIdHex(hex: String): PokemonGameEntry? =
        byTitleId[hex.uppercase().padStart(16, '0')]

    fun isPokemonGame(titleId: Long, title: String = ""): Boolean {
        if (findByTitleId(titleId) != null) return true
        val lower = title.lowercase()
        return lower.contains("pokemon") || lower.contains("pokémon") ||
            lower.contains("pikachu") || lower.contains("pokédex") || lower.contains("pokedex")
    }

    fun badgeFor(titleId: Long, title: String = ""): String? {
        findByTitleId(titleId)?.let { return it.badge }
        if (isPokemonGame(titleId, title)) return "PKMN"
        return null
    }

    fun allEntries(): List<PokemonGameEntry> = entries
}
