// Poké3DS - Built-in Universal 3DS Pokémon Save Editor
// Licensed under GPLv2 or any later version (see license.txt)
package com.poke3ds.editor.engine

object SaveManager {
    /**
     * Auto-detects the save format from exact byte length, structural checksums,
     * and optional 3DS Title ID (handles both retail releases and patched ROM hacks!).
     */
    fun detectAndLoad(rawBytes: ByteArray, titleId: Long = 0L, fileName: String = ""): PokemonSave {
        val buf = rawBytes.copyOf()
        val entry = PokemonGameCatalog.findByTitleId(titleId)

        // 1. Exact Gen 6 / Gen 7 mainline sizes (covers all ROM hacks too!)
        when (buf.size) {
            Gen6Save.SIZE_XY -> return Gen6Save(buf, SaveFormat.GEN6_XY)
            Gen6Save.SIZE_ORAS -> return Gen6Save(buf, SaveFormat.GEN6_ORAS)
            Gen7Save.SIZE_SM -> return Gen7Save(buf, SaveFormat.GEN7_SM)
            Gen7Save.SIZE_USUM -> return Gen7Save(buf, SaveFormat.GEN7_USUM)
        }

        // 2. Virtual Console Gen 1 (32 KB) or Gen 2 (32 KB / 64 KB)
        if (buf.size == VcGen1Save.SIZE || buf.size == 0x10000) {
            if (entry?.defaultFormat == SaveFormat.VC_GEN1 && buf.size == VcGen1Save.SIZE) {
                return VcGen1Save(buf)
            }
            if (entry?.defaultFormat == SaveFormat.VC_GEN2_C) {
                return VcGen2Save(buf, SaveFormat.VC_GEN2_C)
            }
            if (entry?.defaultFormat == SaveFormat.VC_GEN2_GS) {
                return VcGen2Save(buf, SaveFormat.VC_GEN2_GS)
            }
            // Fallback: probe checksums directly!
            if (buf.size == VcGen1Save.SIZE) {
                val g1 = VcGen1Save(buf)
                if (g1.isChecksumValid) return g1
            }
            val g2c = VcGen2Save(buf, SaveFormat.VC_GEN2_C)
            if (g2c.isChecksumValid) return g2c
            val g2gs = VcGen2Save(buf, SaveFormat.VC_GEN2_GS)
            if (g2gs.isChecksumValid) return g2gs
        }

        // 3. Universal / Spinoff fallback (works for EVERY 3DS Pokémon game!)
        val note = if (entry != null) {
            "${entry.name} (${entry.badge}) — ${entry.notes.ifBlank { "Universal Value Scanner, Two-Save Diff Finder & Hex Patcher ready." }}"
        } else {
            "File '$fileName' (${buf.size} bytes) — Universal Value Scanner, Two-Save Diff Finder & Hex Patcher ready."
        }
        return UniversalSave(buf, note)
    }

    /**
     * Builds the Azahar/Citra relative SDMC save directory for any 3DS Title ID.
     */
    fun relativeSaveDir(titleId: Long): String {
        val hex = String.format("%016x", titleId)
        val high = hex.substring(0, 8)
        val low = hex.substring(8, 16)
        return "sdmc/Nintendo 3DS/00000000000000000000000000000000/00000000000000000000000000000000/title/$high/$low/data/00000001"
    }

    fun relativeExtDataDir(titleId: Long): String {
        val hex = String.format("%016X", titleId)
        val extId = hex.substring(8, 14).padStart(8, '0')
        return "sdmc/Nintendo 3DS/00000000000000000000000000000000/00000000000000000000000000000000/extdata/00000000/$extId"
    }
}
