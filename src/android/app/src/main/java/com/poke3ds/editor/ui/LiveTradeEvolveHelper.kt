// Poké3DS - Live In-Game Trade Evolution UI Helper (works across ALL Pokémon games!)
// Licensed under GPLv2 or any later version (see license.txt)
package com.poke3ds.editor.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.poke3ds.editor.engine.GameData
import com.poke3ds.editor.engine.LivePartySlotCandidate
import com.poke3ds.editor.engine.PkxCrypto
import com.poke3ds.editor.engine.PkxGen67Codec
import com.poke3ds.editor.engine.PokemonGameCatalog
import com.poke3ds.editor.engine.SaveFormat
import com.poke3ds.editor.engine.TradeEvoRule
import com.poke3ds.editor.engine.TradeEvolutionEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.citra.citra_emu.NativeLibrary
import org.citra.citra_emu.R

object LiveTradeEvolveHelper {
    private fun ensureLoaded(context: Context) {
        SaveStorage.ensureGameDataLoaded(context)
        if (!TradeEvolutionEngine.isLoaded()) {
            val json = context.assets.open("pokeeditor/trade_evos.json")
                .bufferedReader(Charsets.UTF_8).use { it.readText() }
            TradeEvolutionEngine.loadFromJson(json)
        }
    }

    /**
     * Scans the running emulator's FCRAM for the live party across Gen 1 VC, Gen 2 VC,
     * Gen 6 XY/ORAS, Gen 7 SM/USUM (and ROM hacks!), then opens a one-tap evolve dialog.
     */
    fun showLiveTradeEvolveDialog(
        context: Context,
        scope: CoroutineScope,
        titleId: Long,
        onPause: () -> Unit,
        onResume: () -> Unit,
        onHideButton: (() -> Unit)? = null,
        onShowButton: (() -> Unit)? = null
    ) {
        ensureLoaded(context)
        onPause()

        Toast.makeText(context, "Scanning live party…", Toast.LENGTH_SHORT).show()

        scope.launch {
            val scanResult = withContext(Dispatchers.IO) {
                try {
                    Thread.sleep(40L)
                } catch (_: InterruptedException) {
                }
                scanLiveParty(titleId)
            }

            if (scanResult.partyOffsets.isEmpty()) {
                val msg = if (scanResult.expectedGen > 0) {
                    "No live party was found in RAM yet.\n\nMake sure you have loaded your save in-game and have at least 1 Pokémon in your party, then tap ⇄ Evolve again."
                } else {
                    "No supported Pokémon party was detected in memory yet.\n\nWorks live with Pokémon X/Y, Omega Ruby/Alpha Sapphire, Sun/Moon, Ultra Sun/Ultra Moon, and Virtual Console Red/Blue/Yellow/Green/Gold/Silver/Crystal (plus ROM hacks)."
                }
                MaterialAlertDialogBuilder(context)
                    .setTitle("⇄ Trade Evolution")
                    .setMessage(msg)
                    .setPositiveButton(android.R.string.ok) { _, _ -> onResume() }
                    .apply {
                        if (onHideButton != null) {
                            setNeutralButton("Hide Button") { _, _ ->
                                onHideButton()
                                onResume()
                            }
                        } else if (onShowButton != null) {
                            setNeutralButton("Show Button") { _, _ ->
                                onShowButton()
                                onResume()
                            }
                        }
                    }
                    .setOnCancelListener { onResume() }
                    .show()
                return@launch
            }

            val evolvable = scanResult.candidates.filter { it.rules.isNotEmpty() }
            if (evolvable.isEmpty()) {
                val partyList = scanResult.candidates.joinToString("\n") {
                    "• ${it.entry.nickname.ifBlank { GameData.speciesName(it.entry.species) }} (Lv.${it.entry.level})"
                }
                MaterialAlertDialogBuilder(context)
                    .setTitle("⇄ No Trade Evolutions Ready")
                    .setMessage("Scanned ${scanResult.partyOffsets.size} live party buffer(s) in RAM:\n\n$partyList\n\nNone of these Pokémon evolve by trading (e.g. Kadabra, Machoke, Graveler, Haunter, Onix + Metal Coat, Scyther + Metal Coat, Boldore, Gurdurr, Karrablast, Shelmet, Phantump, Pumpkaboo, etc.).")
                    .setPositiveButton(android.R.string.ok) { _, _ -> onResume() }
                    .apply {
                        if (onHideButton != null) {
                            setNeutralButton("Hide Button") { _, _ ->
                                onHideButton()
                                onResume()
                            }
                        } else if (onShowButton != null) {
                            setNeutralButton("Show Button") { _, _ ->
                                onShowButton()
                                onResume()
                            }
                        }
                    }
                    .setOnCancelListener { onResume() }
                    .show()
                return@launch
            }

            showPickerDialog(
                context = context,
                scope = scope,
                scanResult = scanResult,
                evolvable = evolvable,
                onResume = onResume,
                onHideButton = onHideButton,
                onShowButton = onShowButton
            )
        }
    }

    private data class ScanResult(
        val expectedGen: Int,
        val mode: Int,
        val partyOffsets: IntArray,
        val candidates: List<LivePartySlotCandidate>
    )

    private fun expectedGeneration(titleId: Long): Int {
        val cat = PokemonGameCatalog.findByTitleId(titleId) ?: return 0
        return when (cat.defaultFormat) {
            SaveFormat.VC_GEN1 -> 1
            SaveFormat.VC_GEN2_GS, SaveFormat.VC_GEN2_C -> 2
            SaveFormat.GEN6_XY, SaveFormat.GEN6_ORAS -> 6
            SaveFormat.GEN7_SM, SaveFormat.GEN7_USUM -> 7
            else -> 0
        }
    }

    private fun scanLiveParty(titleId: Long): ScanResult {
        val expectedGen = expectedGeneration(titleId)
        val modesToTry = when (expectedGen) {
            1 -> listOf(1 to 1)
            2 -> listOf(2 to 2)
            6 -> listOf(0 to 6)
            7 -> listOf(0 to 7)
            else -> listOf(0 to 7, 2 to 2, 1 to 1)
        }

        for ((mode, gen) in modesToTry) {
            val offsets = NativeLibrary.findLivePokemonParties(mode)
            if (offsets.isEmpty()) continue
            val primaryOff = offsets[0]
            val candidates = when (mode) {
                0 -> {
                    val raw = NativeLibrary.readFcram(primaryOff, 6 * PkxCrypto.SIZE_PARTY) ?: continue
                    val list = mutableListOf<LivePartySlotCandidate>()
                    for (slot in 0 until 6) {
                        val slice = raw.copyOfRange(slot * PkxCrypto.SIZE_PARTY, (slot + 1) * PkxCrypto.SIZE_PARTY)
                        if (PkxCrypto.isEmptySlot(slice)) continue
                        val entry = PkxGen67Codec.decode(slice, isParty = true, gen = gen)
                        if (!entry.isEmpty && entry.species > 0) {
                            list.add(
                                LivePartySlotCandidate(
                                    slotIndex = slot,
                                    generation = gen,
                                    entry = entry,
                                    rules = TradeEvolutionEngine.getRulesFor(entry.species, gen),
                                    originalBytes = slice
                                )
                            )
                        }
                    }
                    list
                }
                1 -> {
                    val raw = NativeLibrary.readFcram(primaryOff, TradeEvolutionEngine.GEN1_PARTY_BLOCK_SIZE) ?: continue
                    TradeEvolutionEngine.decodeGen1WramParty(raw)
                }
                2 -> {
                    val raw = NativeLibrary.readFcram(primaryOff, TradeEvolutionEngine.GEN2_PARTY_BLOCK_SIZE) ?: continue
                    TradeEvolutionEngine.decodeGen2WramParty(raw)
                }
                else -> emptyList()
            }
            if (candidates.isNotEmpty()) {
                return ScanResult(gen, mode, offsets, candidates)
            }
        }
        return ScanResult(expectedGen, -1, IntArray(0), emptyList())
    }

    private fun applyLiveEvolution(
        scanResult: ScanResult,
        candidate: LivePartySlotCandidate,
        rule: TradeEvoRule,
        consumeItem: Boolean
    ): Pair<Boolean, Int> {
        val evolved = TradeEvolutionEngine.evolvePokemonEntry(
            original = candidate.entry,
            rule = rule,
            gen = candidate.generation,
            consumeItem = consumeItem
        )
        var copiesUpdated = 0

        when (scanResult.mode) {
            0 -> {
                val newEnc = PkxGen67Codec.encode(evolved, isParty = true)
                val updatedOffsets = mutableSetOf<Int>()
                // 1. Update every discovered 6x260 live party buffer copy
                for (partyOff in scanResult.partyOffsets) {
                    val slotOff = partyOff + candidate.slotIndex * PkxCrypto.SIZE_PARTY
                    val cur = NativeLibrary.readFcram(slotOff, PkxCrypto.SIZE_PARTY) ?: continue
                    if (cur.contentEquals(candidate.originalBytes)) {
                        if (NativeLibrary.writeFcram(slotOff, newEnc)) {
                            updatedOffsets.add(slotOff)
                            copiesUpdated++
                        }
                    }
                }
                // 2. Also update any duplicate encrypted 260-byte copy in FCRAM (e.g. battle/save-block mirror!)
                val extraHits = NativeLibrary.findBytesInFcram(candidate.originalBytes, 16)
                for (hitOff in extraHits) {
                    if (hitOff in updatedOffsets) continue
                    if (NativeLibrary.writeFcram(hitOff, newEnc)) {
                        updatedOffsets.add(hitOff)
                        copiesUpdated++
                    }
                }
            }
            1 -> {
                for (partyOff in scanResult.partyOffsets) {
                    val wram = NativeLibrary.readFcram(partyOff, TradeEvolutionEngine.GEN1_PARTY_BLOCK_SIZE) ?: continue
                    if (TradeEvolutionEngine.applyGen1WramEvolution(wram, candidate.slotIndex, evolved)) {
                        if (NativeLibrary.writeFcram(partyOff, wram)) copiesUpdated++
                    }
                }
            }
            2 -> {
                for (partyOff in scanResult.partyOffsets) {
                    val wram = NativeLibrary.readFcram(partyOff, TradeEvolutionEngine.GEN2_PARTY_BLOCK_SIZE) ?: continue
                    if (TradeEvolutionEngine.applyGen2WramEvolution(wram, candidate.slotIndex, evolved)) {
                        if (NativeLibrary.writeFcram(partyOff, wram)) copiesUpdated++
                    }
                }
            }
        }
        return (copiesUpdated > 0) to copiesUpdated
    }

    private fun showPickerDialog(
        context: Context,
        scope: CoroutineScope,
        scanResult: ScanResult,
        evolvable: List<LivePartySlotCandidate>,
        onResume: () -> Unit,
        onHideButton: (() -> Unit)?,
        onShowButton: (() -> Unit)?
    ) {
        val dp = context.resources.displayMetrics.density
        fun px(v: Int) = (v * dp).toInt()

        val scroll = ScrollView(context)
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(16), px(10), px(16), px(10))
        }
        scroll.addView(col)

        col.addView(TextView(context).apply {
            text = "Tap a Pokémon below to evolve it live in memory (no trading needed). Open your Party/Summary screen to view it, then save normally in-game to keep it."
            textSize = 12f
            setPadding(0, 0, 0, px(10))
        })

        var dialogRef: androidx.appcompat.app.AlertDialog? = null

        fun triggerEvolution(cand: LivePartySlotCandidate, rule: TradeEvoRule, consumeItem: Boolean) {
            dialogRef?.dismiss()
            scope.launch {
                val (ok, copies) = withContext(Dispatchers.IO) {
                    applyLiveEvolution(scanResult, cand, rule, consumeItem)
                }
                val fromName = GameData.speciesName(cand.entry.species)
                val toName = GameData.speciesName(rule.toSpecies)
                if (ok) {
                    Toast.makeText(
                        context,
                        "$fromName evolved into $toName! ($copies live ${if (copies == 1) "copy" else "copies"} updated — save in-game to keep)",
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    Toast.makeText(context, "Could not update live party memory.", Toast.LENGTH_LONG).show()
                }
                onResume()
            }
        }

        val readyPairs = mutableListOf<Pair<LivePartySlotCandidate, TradeEvoRule>>()

        evolvable.forEach { cand ->
            cand.rules.forEach { rule ->
                val hasItem = TradeEvolutionEngine.hasRequiredItem(cand.entry, rule)
                if (hasItem) readyPairs.add(cand to rule)

                val card = MaterialCardView(context).apply {
                    radius = px(12).toFloat()
                    setContentPadding(px(10), px(8), px(10), px(8))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = px(8) }
                }
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val img = ImageView(context).apply {
                    layoutParams = LinearLayout.LayoutParams(px(46), px(46))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    val bmp = SaveStorage.loadPokemonSprite(context, rule.toSpecies, cand.entry.isShiny)
                    if (bmp != null) setImageBitmap(bmp) else setImageResource(R.drawable.ic_pokeball_small)
                }
                val info = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    setPadding(px(10), 0, px(8), 0)
                }
                val srcLabel = cand.entry.nickname.ifBlank { GameData.speciesName(cand.entry.species) }
                val dstLabel = GameData.speciesName(rule.toSpecies)
                info.addView(TextView(context).apply {
                    text = "$srcLabel → $dstLabel"
                    textSize = 14f
                    setTypeface(typeface, Typeface.BOLD)
                })
                val sub = when {
                    rule.requiredItem > 0 && hasItem ->
                        "Lv.${cand.entry.level} • Holds ${rule.requiredItemName} (consumed)"
                    rule.requiredItem > 0 ->
                        "Lv.${cand.entry.level} • Needs ${rule.requiredItemName} (can bypass)"
                    rule.method == "TradeShelmetKarrablast" ->
                        "Lv.${cand.entry.level} • Trade evo (no partner needed)"
                    else ->
                        "Lv.${cand.entry.level} • Ready to evolve!"
                }
                info.addView(TextView(context).apply {
                    text = sub
                    textSize = 11f
                })
                val btn = MaterialButton(
                    context,
                    null,
                    if (hasItem) com.google.android.material.R.attr.materialButtonStyle
                    else com.google.android.material.R.attr.materialButtonOutlinedStyle
                ).apply {
                    text = if (hasItem) "Evolve" else "Force"
                    textSize = 11f
                    minWidth = 0
                    minimumWidth = 0
                    setPadding(px(12), px(4), px(12), px(4))
                    if (hasItem) {
                        setBackgroundColor(Color.parseColor("#E53935"))
                        setTextColor(Color.WHITE)
                    }
                    setOnClickListener { triggerEvolution(cand, rule, consumeItem = hasItem) }
                }
                row.addView(img)
                row.addView(info)
                row.addView(btn)
                card.addView(row)
                col.addView(card)
            }
        }

        val builder = MaterialAlertDialogBuilder(context)
            .setTitle("⇄ Live Trade Evolution")
            .setView(scroll)
            .setNegativeButton(android.R.string.cancel) { _, _ -> onResume() }
            .setOnCancelListener { onResume() }

        if (readyPairs.size >= 2) {
            // Avoid evolving the same branching slot (e.g. Clamperl) twice in one batch
            val uniqueReady = readyPairs.distinctBy { it.first.slotIndex }
            if (uniqueReady.size >= 2) {
                builder.setPositiveButton("Evolve All (${uniqueReady.size})") { _, _ ->
                    scope.launch {
                        var count = 0
                        withContext(Dispatchers.IO) {
                            uniqueReady.forEach { (cand, rule) ->
                                if (applyLiveEvolution(scanResult, cand, rule, consumeItem = true).first) {
                                    count++
                                }
                            }
                        }
                        Toast.makeText(
                            context,
                            "Evolved $count Pokémon! Open Party screen & save in-game to keep.",
                            Toast.LENGTH_LONG
                        ).show()
                        onResume()
                    }
                }
            }
        }
        if (onHideButton != null) {
            builder.setNeutralButton("Hide Button") { _, _ ->
                onHideButton()
                onResume()
            }
        } else if (onShowButton != null) {
            builder.setNeutralButton("Show Button") { _, _ ->
                onShowButton()
                onResume()
            }
        }
        dialogRef = builder.show()
    }
}
