// Poké3DS - Unit tests for TradeEvolutionEngine across Gen 1, Gen 2, Gen 6, and Gen 7
package com.poke3ds.editor.engine

import org.junit.Assert.*
import org.junit.BeforeClass
import org.junit.Test
import java.io.File

class TradeEvolutionTest {
    companion object {
        private val gamedataFile = File("src/main/assets/pokeeditor/gamedata.json")
        private val tradeEvosFile = File("src/main/assets/pokeeditor/trade_evos.json")

        @BeforeClass
        @JvmStatic
        fun setup() {
            GameData.loadFromJson(gamedataFile.readText(Charsets.UTF_8))
            TradeEvolutionEngine.loadFromJson(tradeEvosFile.readText(Charsets.UTF_8))
        }
    }

    @Test
    fun testAllGenerationsTradeRulesLoaded() {
        assertTrue(TradeEvolutionEngine.getRulesFor(64, 1).any { it.toSpecies == 65 })   // Kadabra -> Alakazam (Gen 1)
        assertTrue(TradeEvolutionEngine.getRulesFor(95, 2).any { it.toSpecies == 208 && it.requiredItem == 143 }) // Onix + Metal Coat -> Steelix (Gen 2)
        assertTrue(TradeEvolutionEngine.getRulesFor(123, 6).any { it.toSpecies == 212 && it.requiredItem == 233 }) // Scyther + Metal Coat -> Scizor (Gen 6)
        assertEquals(2, TradeEvolutionEngine.getRulesFor(366, 6).size) // Clamperl -> Huntail / Gorebyss
        assertTrue(TradeEvolutionEngine.getRulesFor(588, 6).any { it.toSpecies == 589 }) // Karrablast -> Escavalier
        assertTrue(TradeEvolutionEngine.getRulesFor(616, 6).any { it.toSpecies == 617 }) // Shelmet -> Accelgor
        assertTrue(TradeEvolutionEngine.getRulesFor(682, 7).any { it.toSpecies == 683 && it.requiredItem == 647 }) // Spritzee + Sachet -> Aromatisse
        assertTrue(TradeEvolutionEngine.getRulesFor(684, 7).any { it.toSpecies == 685 && it.requiredItem == 646 }) // Swirlix + Whipped Dream -> Slurpuff
        assertTrue(TradeEvolutionEngine.getRulesFor(75, 7).any { it.toSpecies == 76 && it.keepForm }) // Alolan Graveler keeps form 1
    }

    @Test
    fun testGen6_HeldItemConsumed_FormPreserved_NicknameKept() {
        val scyther = PokemonEntry(
            isEmpty = false, generation = 6, species = 123, nickname = "Scyther", isNicknamed = false,
            level = 30, nature = 3, ability = 101, abilityNumber = 2, heldItem = 233,
            ivs = intArrayOf(31, 31, 31, 31, 31, 31), evs = intArrayOf(0, 252, 0, 0, 0, 0),
            statHpCurrent = 80, statHpMax = 80, hasPartyStats = true
        )
        val rule = TradeEvolutionEngine.getRulesFor(123, 6).first()
        assertTrue(TradeEvolutionEngine.hasRequiredItem(scyther, rule))
        val scizor = TradeEvolutionEngine.evolvePokemonEntry(scyther, rule, 6, consumeItem = true)
        assertEquals(212, scizor.species)
        assertEquals("Scizor", scizor.nickname)
        assertEquals(0, scizor.heldItem) // Metal Coat consumed!
        assertEquals(101, scizor.ability) // Technician kept in slot 2!
        assertEquals(scizor.statHpMax, scizor.statHpCurrent)

        // Custom nickname & custom unrestricted ability & form preserved (Pumpkaboo form 2 -> Gourgeist form 2)
        val pumpkaboo = PokemonEntry(
            isEmpty = false, generation = 6, species = 710, form = 2,
            nickname = "SPOOKY", isNicknamed = true, level = 25,
            ability = 3, abilityNumber = 1, // custom Speed Boost
            statHpCurrent = 40, statHpMax = 80, hasPartyStats = true
        )
        val gRule = TradeEvolutionEngine.getRulesFor(710, 6).first()
        val gourgeist = TradeEvolutionEngine.evolvePokemonEntry(pumpkaboo, gRule, 6)
        assertEquals(711, gourgeist.species)
        assertEquals(2, gourgeist.form) // kept form!
        assertEquals("SPOOKY", gourgeist.nickname) // kept custom nickname!
        assertEquals(3, gourgeist.ability) // kept custom ability!
        // HP ratio ~50% preserved
        assertTrue(gourgeist.statHpCurrent in (gourgeist.statHpMax / 2 - 1)..(gourgeist.statHpMax / 2 + 1))
    }

    @Test
    fun testGen7_AlolanGravelerKeepsAlolanForm() {
        val aGrav = PokemonEntry(
            isEmpty = false, generation = 7, species = 75, form = 1,
            nickname = "Graveler", isNicknamed = false, level = 35,
            statHpCurrent = 90, statHpMax = 90, hasPartyStats = true
        )
        val rule = TradeEvolutionEngine.getRulesFor(75, 7).first()
        val aGolem = TradeEvolutionEngine.evolvePokemonEntry(aGrav, rule, 7)
        assertEquals(76, aGolem.species)
        assertEquals(1, aGolem.form)
        assertEquals("Golem", aGolem.nickname)
    }

    @Test
    fun testGen1AndGen2_WramLivePartyDecodeAndPatch() {
        // Gen 1 Kadabra -> Alakazam
        val w1 = ByteArray(TradeEvolutionEngine.GEN1_PARTY_BLOCK_SIZE)
        val kadabraInt = GameData.gen1DexToInt[64]
        val alakazamInt = GameData.gen1DexToInt[65]
        w1[0] = 1
        w1[1] = kadabraInt.toByte()
        w1[2] = 0xFF.toByte()
        w1[8] = kadabraInt.toByte()
        Checksums.writeU16BE(w1, 8 + 0x01, 50) // curHP
        w1[8 + 0x21] = 30 // level
        Checksums.writeU16BE(w1, 8 + 0x22, 60) // maxHP
        val nickOff1 = 8 + 6 * 44 + 6 * 11
        PkxCrypto.writeGen12String(w1, nickOff1, 11, "KADABRA", 10)

        val c1 = TradeEvolutionEngine.decodeGen1WramParty(w1)
        assertEquals(1, c1.size)
        assertEquals(64, c1[0].entry.species)
        val evo1 = TradeEvolutionEngine.evolvePokemonEntry(c1[0].entry, c1[0].rules.first(), 1)
        assertTrue(TradeEvolutionEngine.applyGen1WramEvolution(w1, 0, evo1))
        assertEquals(alakazamInt, w1[1].toInt() and 0xFF)
        assertEquals(alakazamInt, w1[8].toInt() and 0xFF)
        assertEquals("ALAKAZAM", PkxCrypto.readGen12String(w1, nickOff1, 11))

        // Gen 2 Onix + Metal Coat -> Steelix
        val w2 = ByteArray(TradeEvolutionEngine.GEN2_PARTY_BLOCK_SIZE)
        w2[0] = 1
        w2[1] = 95
        w2[2] = 0xFF.toByte()
        w2[8] = 95
        w2[9] = 143.toByte() // Metal Coat
        w2[8 + 0x1F] = 35
        Checksums.writeU16BE(w2, 8 + 0x22, 80)
        Checksums.writeU16BE(w2, 8 + 0x24, 80)
        val nickOff2 = 8 + 6 * 48 + 6 * 11
        PkxCrypto.writeGen12String(w2, nickOff2, 11, "ONIX", 10)

        val c2 = TradeEvolutionEngine.decodeGen2WramParty(w2)
        assertEquals(1, c2.size)
        assertEquals(95, c2[0].entry.species)
        assertTrue(TradeEvolutionEngine.hasRequiredItem(c2[0].entry, c2[0].rules.first()))
        val evo2 = TradeEvolutionEngine.evolvePokemonEntry(c2[0].entry, c2[0].rules.first(), 2, consumeItem = true)
        assertTrue(TradeEvolutionEngine.applyGen2WramEvolution(w2, 0, evo2))
        assertEquals(208, w2[1].toInt() and 0xFF)
        assertEquals(208, w2[8].toInt() and 0xFF)
        assertEquals(0, w2[9].toInt() and 0xFF) // Metal Coat consumed!
        assertEquals("STEELIX", PkxCrypto.readGen12String(w2, nickOff2, 11))
    }
}
