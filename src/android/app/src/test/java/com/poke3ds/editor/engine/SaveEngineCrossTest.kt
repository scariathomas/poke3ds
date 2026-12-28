// Poké3DS - Cross-verification unit test suite against PKHeX.Core fixtures
package com.poke3ds.editor.engine

import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File

class SaveEngineCrossTest {
    companion object {
        private val fixturesDir = File(
            System.getProperty("poke3ds.fixturesDir")
                ?: System.getenv("POKE3DS_FIXTURES_DIR")
                ?: "build/test-fixtures"
        )
        private val outputsDir = File(
            System.getProperty("poke3ds.outputsDir")
                ?: System.getenv("POKE3DS_OUTPUTS_DIR")
                ?: "build/test-outputs"
        )
        private val gamedataFile = File("src/main/assets/pokeeditor/gamedata.json")

        @BeforeClass
        @JvmStatic
        fun setup() {
            GameData.loadFromJson(gamedataFile.readText(Charsets.UTF_8))
            outputsDir.mkdirs()
        }

        private fun readFixtureOrSkip(name: String): ByteArray {
            val file = File(fixturesDir, name)
            assumeTrue("Optional fixture $name not present in ${fixturesDir.path}", file.exists())
            return file.readBytes()
        }
    }

    @Test
    fun testGen6XY_RoundTripAndUnrestrictedEdit() {
        val raw = readFixtureOrSkip("xy_main")
        val sav = SaveManager.detectAndLoad(raw, 0x0004000000055D00L, "main")
        assertEquals(SaveFormat.GEN6_XY, sav.format)
        assertTrue("XY fixture checksum must be valid!", sav.isChecksumValid)
        assertEquals("RED", sav.trainer.name)
        assertEquals(5000, sav.trainer.money)

        val party = sav.getParty()
        assertEquals(6, party[0].species)
        assertEquals("BLAZE", party[0].nickname)
        assertEquals(36, party[0].level)
        assertEquals(53, party[0].moves[0])

        val box0 = sav.getBox(0)
        assertEquals(25, box0[0].species)
        assertEquals("SPARK", box0[0].nickname)

        // Edit Trainer, Bag, Pokédex, Party (UNRESTRICTED EVs = 255x6, custom stats, shiny, ability!)
        sav.trainer.name = "ASH"
        sav.trainer.money = 987654
        sav.trainer.bp = 777
        sav.trainer.badgesOrStamps = 0xFF
        sav.pockets[0].items.add(BagItem(1, 99)) // Master Ball x99
        sav.unlockAllPokedex()

        val p0 = party[0].copyEntry().apply {
            level = 100
            exp = GameData.expForLevel(100, GameData.getExpGrowth(species, 6))
            isShiny = true
            ability = 70 // Drought (custom ability override!)
            heldItem = 234 // Leftovers
            moves = intArrayOf(53, 89, 76, 355)
            movePps = intArrayOf(24, 16, 16, 16)
            movePpUps = intArrayOf(3, 3, 3, 3)
            ivs = intArrayOf(31, 31, 31, 31, 31, 31)
            evs = intArrayOf(255, 255, 255, 255, 255, 255) // UNRESTRICTED 1530 total EVs!
            statHpCurrent = 999
            statHpMax = 999
            statAtk = 777
            hasPartyStats = true
        }
        sav.setPartySlot(0, p0)

        // Add Mewtwo to Box 1 Slot 2
        val m2 = PokemonEntry(
            isEmpty = false, generation = 6, species = 150, nickname = "MEWTWO", isNicknamed = true,
            otName = "ASH", tid = 12345, sid = 54321, level = 70,
            exp = GameData.expForLevel(70, GameData.getExpGrowth(150, 6)),
            nature = 15, ability = 46, abilityNumber = 1, ball = 1, isShiny = true,
            moves = intArrayOf(94, 396, 58, 105), movePps = intArrayOf(10, 20, 10, 10),
            ivs = intArrayOf(31, 31, 31, 31, 31, 31), evs = intArrayOf(255, 0, 0, 255, 255, 0),
            version = 24, language = 2, metLevel = 70
        )
        sav.setBoxSlot(0, 1, m2)

        val outBytes = sav.toFinalBytes()
        File(outputsDir, "xy_main").writeBytes(outBytes)

        // Reload in Kotlin engine
        val reloaded = SaveManager.detectAndLoad(outBytes, 0x0004000000055D00L)
        assertTrue("Edited XY checksum must be valid!", reloaded.isChecksumValid)
        assertEquals("ASH", reloaded.trainer.name)
        assertEquals(987654, reloaded.trainer.money)
        assertEquals(1, reloaded.pockets[0].items[0].itemId)
        assertEquals(99, reloaded.pockets[0].items[0].count)
        assertTrue(reloaded.getParty()[0].isShiny)
        assertEquals(255, reloaded.getParty()[0].evs[0])
        assertEquals(255, reloaded.getParty()[0].evs[5])
        assertEquals(999, reloaded.getParty()[0].statHpMax)
        assertEquals(150, reloaded.getBox(0)[1].species)
    }

    @Test
    fun testGen6ORAS_RoundTrip() {
        val raw = readFixtureOrSkip("oras_main")
        val sav = SaveManager.detectAndLoad(raw, 0x000400000011C400L, "main")
        assertEquals(SaveFormat.GEN6_ORAS, sav.format)
        assertTrue("ORAS fixture checksum must be valid!", sav.isChecksumValid)
        assertEquals("BRENDAN", sav.trainer.name)

        sav.trainer.money = 555555
        sav.trainer.bp = 432
        sav.pockets[0].items.add(BagItem(1, 50))
        val p0 = sav.getParty()[0].copyEntry().apply {
            isShiny = true
            evs = intArrayOf(255, 255, 255, 255, 255, 255)
        }
        sav.setPartySlot(0, p0)
        val outBytes = sav.toFinalBytes()
        File(outputsDir, "oras_main").writeBytes(outBytes)
        assertTrue(SaveManager.detectAndLoad(outBytes).isChecksumValid)
    }

    @Test
    fun testGen7SM_MemeCryptoAndEdits() {
        val raw = readFixtureOrSkip("sm_main")
        val sav = SaveManager.detectAndLoad(raw, 0x0004000000164800L, "main")
        assertEquals(SaveFormat.GEN7_SM, sav.format)
        assertTrue("SM fixture CRC16Invert + MemeCrypto must be valid!", sav.isChecksumValid)
        assertEquals("SUN", sav.trainer.name)
        assertEquals(727, sav.getParty()[0].species)
        assertEquals(778, sav.getBox(0)[0].species)

        sav.trainer.name = "MOONBOY"
        sav.trainer.money = 1234567
        sav.trainer.bp = 999
        sav.trainer.badgesOrStamps = 0x7FFF
        sav.pockets[0].items.add(BagItem(4, 250)) // Poké Ball x250
        sav.unlockAllPokedex()

        val p0 = sav.getParty()[0].copyEntry().apply {
            isShiny = true
            level = 100
            exp = GameData.expForLevel(100, GameData.getExpGrowth(species, 7))
            evs = intArrayOf(255, 255, 255, 255, 255, 255)
            hyperTrained = booleanArrayOf(true, true, true, true, true, true)
            statHpCurrent = 888
            statHpMax = 888
            hasPartyStats = true
        }
        sav.setPartySlot(0, p0)

        val outBytes = sav.toFinalBytes()
        File(outputsDir, "sm_main").writeBytes(outBytes)
        val reloaded = SaveManager.detectAndLoad(outBytes)
        assertTrue("Edited SM CRC16Invert + MemeCrypto must be valid!", reloaded.isChecksumValid)
        assertEquals("MOONBOY", reloaded.trainer.name)
        assertEquals(1234567, reloaded.trainer.money)
        assertEquals(250, reloaded.pockets[0].items[0].count)
        assertTrue(reloaded.getParty()[0].hyperTrained.all { it })
    }

    @Test
    fun testGen7USUM_MemeCryptoAndEdits() {
        val raw = readFixtureOrSkip("usum_main")
        val sav = SaveManager.detectAndLoad(raw, 0x00040000001B5000L, "main")
        assertEquals(SaveFormat.GEN7_USUM, sav.format)
        assertTrue("USUM fixture CRC16Invert + MemeCrypto must be valid!", sav.isChecksumValid)
        assertEquals("ULTRASUN", sav.trainer.name)

        sav.trainer.money = 7654321
        sav.trainer.bp = 555
        sav.pockets[0].items.add(BagItem(1, 77))
        val p0 = sav.getParty()[0].copyEntry().apply {
            isShiny = true
            evs = intArrayOf(255, 255, 255, 255, 255, 255)
            hyperTrained = booleanArrayOf(true, false, true, true, false, true)
        }
        sav.setPartySlot(0, p0)
        val outBytes = sav.toFinalBytes()
        File(outputsDir, "usum_main").writeBytes(outBytes)
        assertTrue("Edited USUM CRC16Invert + MemeCrypto must be valid!", SaveManager.detectAndLoad(outBytes).isChecksumValid)
    }

    @Test
    fun testVcGen1Red_RoundTrip() {
        val raw = readFixtureOrSkip("g1_red.sav")
        val sav = SaveManager.detectAndLoad(raw, 0x0004000000171000L, "sav.dat")
        assertEquals(SaveFormat.VC_GEN1, sav.format)
        assertTrue("Gen1 fixture checksum must be valid!", sav.isChecksumValid)
        assertEquals("RED", sav.trainer.name)
        assertEquals(25, sav.getParty()[0].species)

        sav.trainer.name = "BLUE"
        sav.trainer.money = 654321
        sav.trainer.badgesOrStamps = 0xFF
        sav.pockets[0].items.add(BagItem(1, 50)) // Master Ball x50
        val p0 = sav.getParty()[0].copyEntry().apply {
            level = 99
            isShiny = true
            evs = intArrayOf(65535, 65535, 65535, 65535, 65535, 65535)
        }
        sav.setPartySlot(0, p0)
        val outBytes = sav.toFinalBytes()
        File(outputsDir, "g1_red.sav").writeBytes(outBytes)
        val reloaded = SaveManager.detectAndLoad(outBytes, 0x0004000000171000L)
        assertTrue("Edited Gen1 checksum must be valid!", reloaded.isChecksumValid)
        assertEquals("BLUE", reloaded.trainer.name)
        assertEquals(654321, reloaded.trainer.money)
    }

    @Test
    fun testVcGen2GoldAndCrystal_RoundTrip() {
        val gRaw = readFixtureOrSkip("g2_gold.sav")
        val gSav = SaveManager.detectAndLoad(gRaw, 0x00040000001B5400L, "sav.dat")
        assertEquals(SaveFormat.VC_GEN2_GS, gSav.format)
        assertTrue("Gold fixture checksum must be valid!", gSav.isChecksumValid)
        assertEquals("GOLD", gSav.trainer.name)
        assertEquals(157, gSav.getParty()[0].species)
        gSav.trainer.name = "SILVER"
        gSav.trainer.money = 444444
        gSav.trainer.badgesOrStamps = 0xFFFF
        gSav.pockets[0].items.add(BagItem(1, 10))
        val gOut = gSav.toFinalBytes()
        File(outputsDir, "g2_gold.sav").writeBytes(gOut)
        assertTrue("Edited Gold checksum must be valid!", SaveManager.detectAndLoad(gOut, 0x00040000001B5400L).isChecksumValid)

        val cRaw = readFixtureOrSkip("g2_crystal.sav")
        val cSav = SaveManager.detectAndLoad(cRaw, 0x00040000001D7D00L, "sav.dat")
        assertEquals(SaveFormat.VC_GEN2_C, cSav.format)
        assertTrue("Crystal fixture checksum must be valid!", cSav.isChecksumValid)
        assertEquals("KRIS", cSav.trainer.name)
        cSav.trainer.name = "LYRA"
        cSav.trainer.money = 888888
        cSav.trainer.badgesOrStamps = 0xFFFF
        val cOut = cSav.toFinalBytes()
        File(outputsDir, "g2_crystal.sav").writeBytes(cOut)
        assertTrue("Edited Crystal checksum must be valid!", SaveManager.detectAndLoad(cOut, 0x00040000001D7D00L).isChecksumValid)
    }

    @Test
    fun testUniversalSpinoff_ScannerAndDiff() {
        val fakeSave = ByteArray(1024)
        Checksums.writeU32LE(fakeSave, 0x100, 123456L)
        val u = SaveManager.detectAndLoad(fakeSave, 0x0004000000164600L, "savedata.bin") as UniversalSave
        val hits = u.scanUInt32LE(123456L)
        assertTrue(hits.any { it.offset == 0x100 })
        val backup = fakeSave.copyOf()
        u.patchU32LE(0x100, 999999L)
        val diffs = u.diffAgainst(backup)
        assertTrue(diffs.isNotEmpty())
        assertEquals(0x100, diffs[0].offset)
    }

    @Test
    fun testOptionalExternalRealSave() {
        val path = System.getProperty("poke3ds.realOrasPath")
            ?: System.getenv("POKE3DS_REAL_ORAS_PATH")
            ?: return
        val file = File(path)
        if (!file.exists()) return
        val raw = file.readBytes()
        val sav = SaveManager.detectAndLoad(raw, 0x000400000011C400L, "main")
        assertEquals(SaveFormat.GEN6_ORAS, sav.format)
        assertTrue("Real ORAS save checksum must be valid!", sav.isChecksumValid)
        val origName = sav.trainer.name
        assertTrue(origName.isNotEmpty())

        // Simulate adding a shiny Lv.50 Pikachu into empty party slot #0 with calculated stats
        sav.trainer.money = 999999
        sav.trainer.badgesOrStamps = 0xFF
        sav.pockets[0].items.add(BagItem(1, 50))
        val p = PokemonEntry(
            isEmpty = false, generation = 6, species = 25, nickname = "Pikachu", isNicknamed = false,
            otName = origName, tid = sav.trainer.tid, sid = sav.trainer.sid, level = 50,
            exp = GameData.expForLevel(50, GameData.getExpGrowth(25, 6)),
            nature = 13, ability = 9, abilityNumber = 1, ball = 4, isShiny = true,
            moves = intArrayOf(85, 98, 231, 86), movePps = intArrayOf(24, 48, 24, 32),
            movePpUps = intArrayOf(3, 3, 3, 3), ivs = intArrayOf(31, 31, 31, 31, 31, 31),
            evs = intArrayOf(255, 255, 255, 255, 255, 255), version = 27, language = 2,
            metLevel = 5, hasPartyStats = true
        )
        val calc = GameData.calculateGen67Stats(p, 6)
        p.statHpCurrent = calc[0]; p.statHpMax = calc[0]
        p.statAtk = calc[1]; p.statDef = calc[2]; p.statSpe = calc[3]
        p.statSpa = calc[4]; p.statSpd = calc[5]
        sav.setPartySlot(0, p)

        val outBytes = sav.toFinalBytes()
        File(outputsDir, "real_oras_edited").writeBytes(outBytes)

        val reloaded = SaveManager.detectAndLoad(outBytes, 0x000400000011C400L, "main")
        assertTrue("Edited real ORAS checksum must be valid!", reloaded.isChecksumValid)
        assertEquals(999999, reloaded.trainer.money)
        assertEquals(25, reloaded.getParty()[0].species)
        assertTrue(reloaded.getParty()[0].isShiny)
        assertTrue(reloaded.getParty()[0].statHpMax > 100)

        // Verify empty party slots 1..5 are EXACT encrypted empty PK6 (NOT raw 0x00 Bad Egg bytes!)
        val expectedEmpty = PkxCrypto.emptySlotBytes(isParty = true)
        for (slot in 1 until 6) {
            val off = 0x14200 + slot * PkxCrypto.SIZE_PARTY
            val slice = outBytes.copyOfRange(off, off + PkxCrypto.SIZE_PARTY)
            assertArrayEquals("Party slot $slot must match encrypted empty PK6!", expectedEmpty, slice)
        }

        // Verify legacy raw 0x00*260 empty slots get auto-repaired on toFinalBytes()!
        val damaged = outBytes.copyOf()
        for (slot in 1 until 6) {
            val off = 0x14200 + slot * PkxCrypto.SIZE_PARTY
            damaged.fill(0, off, off + PkxCrypto.SIZE_PARTY)
        }
        val repaired = SaveManager.detectAndLoad(damaged, 0x000400000011C400L, "main").toFinalBytes()
        for (slot in 1 until 6) {
            val off = 0x14200 + slot * PkxCrypto.SIZE_PARTY
            val slice = repaired.copyOfRange(off, off + PkxCrypto.SIZE_PARTY)
            assertArrayEquals("Repaired slot $slot must match encrypted empty PK6!", expectedEmpty, slice)
        }
        assertTrue(SaveManager.detectAndLoad(repaired, 0x000400000011C400L, "main").isChecksumValid)

        // Verify retail empty PC box slot (EC=0, Sanity=0, Chk=0x0545, Species=0) is detected empty
        val boxSlot0 = raw.copyOfRange(0x33000, 0x33000 + PkxCrypto.SIZE_STORED)
        assertTrue("Retail empty box slot with dummy checksum must be empty!", PkxCrypto.isEmptySlot(boxSlot0))
    }
}
