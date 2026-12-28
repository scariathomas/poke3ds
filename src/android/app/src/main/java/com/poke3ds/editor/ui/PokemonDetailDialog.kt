// Poké3DS - Built-in Universal 3DS Pokémon Save Editor
// Licensed under GPLv2 or any later version (see license.txt)
package com.poke3ds.editor.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.poke3ds.editor.engine.GameData
import com.poke3ds.editor.engine.PokemonEntry
import com.poke3ds.editor.engine.PokemonSave
import com.poke3ds.editor.engine.TradeEvolutionEngine

object PokemonDetailDialog {
    private val STAT_LABELS = arrayOf("HP", "Atk", "Def", "Spe", "SpA", "SpD")

    fun show(
        context: Context,
        save: PokemonSave,
        initial: PokemonEntry,
        isPartySlot: Boolean,
        slotLabel: String,
        onSave: (PokemonEntry) -> Unit,
        onCloneToBox: ((PokemonEntry) -> Unit)? = null,
        onDelete: (() -> Unit)? = null,
        onExportPkx: ((PokemonEntry) -> Unit)? = null
    ) {
        val wasEmpty = initial.isEmpty || initial.species <= 0
        val isGen12 = save.generation <= 2
        val entry = if (wasEmpty) {
            val sp = 25
            val e = PokemonEntry(
                isEmpty = false,
                generation = save.generation,
                species = sp,
                nickname = GameData.speciesName(sp),
                isNicknamed = false,
                otName = save.trainer.name.ifBlank { "RED" },
                tid = save.trainer.tid,
                sid = save.trainer.sid,
                level = 50,
                exp = GameData.expForLevel(50, GameData.getExpGrowth(sp, save.generation)),
                nature = 0,
                ability = GameData.getSpeciesAbilities(sp, save.generation)[0].takeIf { it > 0 } ?: 9,
                abilityNumber = 1,
                ball = 4,
                moves = intArrayOf(85, 98, 231, 86),
                movePps = intArrayOf(15, 30, 15, 20),
                ivs = IntArray(6) { if (isGen12) 15 else 31 },
                evs = IntArray(6),
                version = when (save.format) {
                    com.poke3ds.editor.engine.SaveFormat.GEN7_USUM -> 32
                    com.poke3ds.editor.engine.SaveFormat.GEN7_SM -> 30
                    com.poke3ds.editor.engine.SaveFormat.GEN6_ORAS -> 27
                    com.poke3ds.editor.engine.SaveFormat.GEN6_XY -> 24
                    else -> 1
                },
                language = save.trainer.language.coerceIn(1, 9),
                metLevel = 5,
                hasPartyStats = isPartySlot
            )
            if (isPartySlot) {
                val calc = if (isGen12) GameData.calculateGen12Stats(e) else GameData.calculateGen67Stats(e, save.generation)
                e.statHpCurrent = calc[0]
                e.statHpMax = calc[0]
                e.statAtk = calc[1]
                e.statDef = calc[2]
                e.statSpe = calc[3]
                e.statSpa = calc[4]
                e.statSpd = calc[5]
            }
            e
        } else {
            initial.copyEntry()
        }

        val dp = context.resources.displayMetrics.density
        fun px(v: Int) = (v * dp).toInt()

        val rootScroll = ScrollView(context)
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(16), px(12), px(16), px(20))
        }
        rootScroll.addView(col)

        fun sectionHeader(text: String) = TextView(context).apply {
            this.text = text
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#E53935"))
            setPadding(0, px(14), 0, px(6))
        }.also { col.addView(it) }

        fun labelRow(lbl: String, view: View) = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, px(3), 0, px(3))
            addView(TextView(context).apply {
                text = lbl
                textSize = 13f
                layoutParams = LinearLayout.LayoutParams(px(96), ViewGroup.LayoutParams.WRAP_CONTENT)
            })
            view.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            addView(view)
        }.also { col.addView(it) }

        fun numInput(value: Int, maxLen: Int = 5) = EditText(context).apply {
            setText(value.toString())
            inputType = InputType.TYPE_CLASS_NUMBER
            isSingleLine = true
        }

        // === Preview Header Card ===
        val previewCard = MaterialCardView(context).apply {
            radius = px(12).toFloat()
            setContentPadding(px(12), px(10), px(12), px(10))
        }
        val previewRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val spriteImg = ImageView(context).apply {
            layoutParams = LinearLayout.LayoutParams(px(72), px(72))
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        val previewMeta = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(px(12), 0, 0, 0)
        }
        val previewTitle = TextView(context).apply {
            textSize = 17f
            setTypeface(typeface, Typeface.BOLD)
        }
        val previewSub = TextView(context).apply { textSize = 12f }
        val shinySwitch = MaterialSwitch(context).apply {
            text = "Shiny ★"
            isChecked = entry.isShiny
        }
        previewMeta.addView(previewTitle)
        previewMeta.addView(previewSub)
        previewMeta.addView(shinySwitch)
        previewRow.addView(spriteImg)
        previewRow.addView(previewMeta)
        previewCard.addView(previewRow)
        col.addView(previewCard)

        val maxSpecies = when (save.generation) { 1 -> 151; 2 -> 251; 6 -> 721; else -> 807 }
        val maxMove = when (save.generation) { 1 -> 165; 2 -> 251; 6 -> 617; else -> 728 }
        val maxItem = when (save.generation) { 1, 2 -> 255; 6 -> 717; else -> 959 }
        val maxAbility = when (save.generation) { 6 -> 188; 7 -> 233; else -> 0 }

        fun refreshPreview() {
            val spName = GameData.speciesName(entry.species)
            previewTitle.text = if (entry.isShiny) "★ $spName" else spName
            previewSub.text = "Lv.${entry.level} • #${entry.species} • ${slotLabel}"
            val bmp = SaveStorage.loadPokemonSprite(context, entry.species, entry.isShiny)
            if (bmp != null) spriteImg.setImageBitmap(bmp)
            else spriteImg.setImageResource(org.citra.citra_emu.R.drawable.ic_pokeball_small)
        }
        shinySwitch.setOnCheckedChangeListener { _, checked ->
            entry.isShiny = checked
            refreshPreview()
        }
        refreshPreview()

        // === Identity ===
        sectionHeader("IDENTITY")
        val speciesBtn = MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "${GameData.speciesName(entry.species)} (#${entry.species})"
        }
        labelRow("Species", speciesBtn)

        val nicknameEdit = EditText(context).apply {
            setText(entry.nickname)
            isSingleLine = true
        }
        labelRow("Nickname", nicknameEdit)

        val levelEdit = numInput(entry.level, 3)
        labelRow("Level (1-100)", levelEdit)

        val abilityBtn = MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle)
        val abilityIdEdit = numInput(entry.ability, 4)
        val abilityDescTxt = TextView(context).apply {
            textSize = 11f
            setPadding(px(4), 0, px(4), px(4))
        }
        val natureBtn = MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle)
        val itemBtn = MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle)
        val ballBtn = MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle)
        val formEdit = numInput(entry.form, 2)
        val friendEdit = numInput(entry.friendship, 3)
        val otEdit = EditText(context).apply { setText(entry.otName); isSingleLine = true }
        val tidEdit = numInput(entry.tid, 5)
        val sidEdit = numInput(entry.sid, 5)
        val eggCheck = CheckBox(context).apply { text = "Is Egg"; isChecked = entry.isEgg }

        fun refreshAbilityInfo() {
            abilityBtn.text = "${GameData.abilityName(entry.ability)} (#${entry.ability})"
            abilityDescTxt.text = GameData.abilityDescription(entry.ability)
        }

        if (save.generation >= 6) {
            natureBtn.text = GameData.natureName(entry.nature)
            labelRow("Nature", natureBtn)
            natureBtn.setOnClickListener {
                val opts = (0..24).map { SearchablePickerDialog.Option(it, GameData.natureName(it)) }
                SearchablePickerDialog.show(context, "Select Nature", opts) { opt ->
                    entry.nature = opt.id
                    natureBtn.text = opt.label
                }
            }

            refreshAbilityInfo()
            labelRow("Ability", abilityBtn)
            labelRow("Custom ID", abilityIdEdit)
            col.addView(abilityDescTxt)
            abilityBtn.setOnClickListener {
                val opts = (1..maxAbility).map { SearchablePickerDialog.Option(it, GameData.abilityName(it)) }
                SearchablePickerDialog.show(context, "Select Ability (Unrestricted)", opts) { opt ->
                    entry.ability = opt.id
                    abilityIdEdit.setText(opt.id.toString())
                    refreshAbilityInfo()
                }
            }
            abilityIdEdit.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    val parsed = s?.toString()?.toIntOrNull() ?: return
                    entry.ability = parsed.coerceIn(0, 255)
                    refreshAbilityInfo()
                }
                override fun afterTextChanged(s: Editable?) {}
            })

            labelRow("Form", formEdit)
            ballBtn.text = GameData.ballName(entry.ball)
            labelRow("Poké Ball", ballBtn)
            ballBtn.setOnClickListener {
                val opts = (1..26).map { SearchablePickerDialog.Option(it, GameData.ballName(it)) }
                SearchablePickerDialog.show(context, "Select Poké Ball", opts) { opt ->
                    entry.ball = opt.id
                    ballBtn.text = opt.label
                }
            }
            col.addView(eggCheck)
        }

        if (save.generation >= 2) {
            itemBtn.text = "${GameData.itemName(entry.heldItem)} (#${entry.heldItem})"
            labelRow("Held Item", itemBtn)
            itemBtn.setOnClickListener {
                val opts = listOf(SearchablePickerDialog.Option(0, "(None)")) +
                    (1..maxItem).map { SearchablePickerDialog.Option(it, GameData.itemName(it)) }
                SearchablePickerDialog.show(context, "Select Held Item", opts) { opt ->
                    entry.heldItem = opt.id
                    itemBtn.text = "${opt.label} (#${opt.id})"
                }
            }
            labelRow("Friendship", friendEdit)
        }

        labelRow("OT Name", otEdit)
        labelRow("TID", tidEdit)
        if (save.generation >= 6) labelRow("SID", sidEdit)

        speciesBtn.setOnClickListener {
            val opts = (1..maxSpecies).map { SearchablePickerDialog.Option(it, GameData.speciesName(it)) }
            SearchablePickerDialog.show(context, "Select Species", opts) { opt ->
                entry.species = opt.id
                speciesBtn.text = "${opt.label} (#${opt.id})"
                if (!entry.isNicknamed) nicknameEdit.setText(GameData.speciesName(opt.id))
                if (wasEmpty && save.generation >= 6) {
                    val defAb = GameData.getSpeciesAbilities(opt.id, save.generation)[0]
                    if (defAb > 0) {
                        entry.ability = defAb
                        abilityIdEdit.setText(defAb.toString())
                        refreshAbilityInfo()
                    }
                }
                refreshPreview()
            }
        }

        // === Moves ===
        sectionHeader("MOVES & PP (UNRESTRICTED)")
        val moveBtns = Array(4) { i ->
            MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = "${GameData.moveName(entry.moves[i])} (#${entry.moves[i]})"
            }
        }
        val ppEdits = Array(4) { i -> numInput(entry.movePps[i], 3) }
        val ppUpEdits = Array(4) { i -> numInput(entry.movePpUps[i], 1) }

        for (i in 0 until 4) {
            labelRow("Move ${i + 1}", moveBtns[i])
            val ppRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(TextView(context).apply { text = "PP: "; textSize = 12f })
                ppEdits[i].layoutParams = LinearLayout.LayoutParams(px(64), ViewGroup.LayoutParams.WRAP_CONTENT)
                addView(ppEdits[i])
                addView(TextView(context).apply { text = "   PP Ups (0-3): "; textSize = 12f })
                ppUpEdits[i].layoutParams = LinearLayout.LayoutParams(px(52), ViewGroup.LayoutParams.WRAP_CONTENT)
                addView(ppUpEdits[i])
            }
            col.addView(ppRow)
            moveBtns[i].setOnClickListener {
                val opts = listOf(SearchablePickerDialog.Option(0, "—")) +
                    (1..maxMove).map { SearchablePickerDialog.Option(it, GameData.moveName(it)) }
                SearchablePickerDialog.show(context, "Select Move ${i + 1}", opts) { opt ->
                    entry.moves[i] = opt.id
                    moveBtns[i].text = "${opt.label} (#${opt.id})"
                    val basePp = if (opt.id == 0) 0 else GameData.getMoveBasePp(opt.id)
                    ppEdits[i].setText(basePp.toString())
                    if (opt.id == 0) ppUpEdits[i].setText("0")
                }
            }
        }

        col.addView(MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "Max All PP Ups (3) & Refill PP"
            setOnClickListener {
                for (i in 0 until 4) {
                    if (entry.moves[i] > 0) {
                        val base = GameData.getMoveBasePp(entry.moves[i])
                        val maxPp = base + (base * 3) / 5
                        ppUpEdits[i].setText("3")
                        ppEdits[i].setText(maxPp.toString())
                    }
                }
            }
        })

        // === IVs / DVs ===
        val maxIv = if (isGen12) 15 else 31
        sectionHeader(if (isGen12) "DVs (0–15) — Shiny uses 10/10/10" else "IVs (0–31)" + if (save.generation >= 7) " & HYPER TRAINING" else "")
        val ivEdits = Array(6) { i -> numInput(entry.ivs[i], 2) }
        val htChecks = Array(6) { i -> CheckBox(context).apply { text = "HT"; isChecked = entry.hyperTrained[i] } }
        for (i in 0 until 6) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(TextView(context).apply {
                    text = STAT_LABELS[i]
                    layoutParams = LinearLayout.LayoutParams(px(56), ViewGroup.LayoutParams.WRAP_CONTENT)
                })
                ivEdits[i].layoutParams = LinearLayout.LayoutParams(px(72), ViewGroup.LayoutParams.WRAP_CONTENT)
                addView(ivEdits[i])
                if (save.generation >= 7) addView(htChecks[i])
            }
            col.addView(row)
        }
        col.addView(MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "Max All ${if (isGen12) "DVs (15)" else "IVs (31)"}"
            setOnClickListener {
                ivEdits.forEach { it.setText(maxIv.toString()) }
                if (save.generation >= 7) htChecks.forEach { it.isChecked = true }
            }
        })

        // === EVs (UNRESTRICTED!) ===
        val maxEv = if (isGen12) 65535 else 255
        sectionHeader(if (isGen12) "STAT EXP (0–65535 EACH)" else "EVs (UNRESTRICTED 0–255 EACH, NO 510 CAP)")
        val evEdits = Array(6) { i -> numInput(entry.evs[i], 5) }
        for (i in 0 until 6) {
            labelRow(STAT_LABELS[i], evEdits[i])
        }
        val evBtnRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        evBtnRow.addView(MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = if (isGen12) "Max 65535" else "Max All 255"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { evEdits.forEach { it.setText(maxEv.toString()) } }
        })
        evBtnRow.addView(MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "Zero All"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = px(8) }
            setOnClickListener { evEdits.forEach { it.setText("0") } }
        })
        col.addView(evBtnRow)

        // === Live Party Stats Override ===
        val curHpEdit = numInput(entry.statHpCurrent, 5)
        val maxHpEdit = numInput(entry.statHpMax, 5)
        val atkEdit = numInput(entry.statAtk, 5)
        val defEdit = numInput(entry.statDef, 5)
        val speEdit = numInput(entry.statSpe, 5)
        val spaEdit = numInput(entry.statSpa, 5)
        val spdEdit = numInput(entry.statSpd, 5)

        fun collectIntoEntry() {
            entry.nickname = nicknameEdit.text.toString().ifBlank { GameData.speciesName(entry.species) }
            entry.isNicknamed = entry.nickname != GameData.speciesName(entry.species)
            entry.level = (levelEdit.text.toString().toIntOrNull() ?: entry.level).coerceIn(1, 100)
            entry.exp = GameData.expForLevel(entry.level, GameData.getExpGrowth(entry.species, save.generation))
            if (save.generation >= 6) {
                entry.ability = (abilityIdEdit.text.toString().toIntOrNull() ?: entry.ability).coerceIn(0, 255)
                entry.form = (formEdit.text.toString().toIntOrNull() ?: entry.form).coerceIn(0, 31)
                entry.isEgg = eggCheck.isChecked
            }
            if (save.generation >= 2) {
                entry.friendship = (friendEdit.text.toString().toIntOrNull() ?: entry.friendship).coerceIn(0, 255)
            }
            entry.otName = otEdit.text.toString().ifBlank { save.trainer.name.ifBlank { "RED" } }
            entry.tid = (tidEdit.text.toString().toIntOrNull() ?: entry.tid).coerceIn(0, 65535)
            entry.sid = (sidEdit.text.toString().toIntOrNull() ?: entry.sid).coerceIn(0, 65535)
            for (i in 0 until 4) {
                entry.movePps[i] = (ppEdits[i].text.toString().toIntOrNull() ?: entry.movePps[i]).coerceIn(0, 255)
                entry.movePpUps[i] = (ppUpEdits[i].text.toString().toIntOrNull() ?: entry.movePpUps[i]).coerceIn(0, 3)
            }
            for (i in 0 until 6) {
                entry.ivs[i] = (ivEdits[i].text.toString().toIntOrNull() ?: entry.ivs[i]).coerceIn(0, maxIv)
                entry.evs[i] = (evEdits[i].text.toString().toIntOrNull() ?: entry.evs[i]).coerceIn(0, maxEv)
                entry.hyperTrained[i] = htChecks[i].isChecked
            }
            if (isPartySlot) {
                entry.hasPartyStats = true
                entry.statHpCurrent = (curHpEdit.text.toString().toIntOrNull() ?: 0).coerceIn(0, 65535)
                entry.statHpMax = (maxHpEdit.text.toString().toIntOrNull() ?: 0).coerceIn(1, 65535)
                entry.statAtk = (atkEdit.text.toString().toIntOrNull() ?: 0).coerceIn(1, 65535)
                entry.statDef = (defEdit.text.toString().toIntOrNull() ?: 0).coerceIn(1, 65535)
                entry.statSpe = (speEdit.text.toString().toIntOrNull() ?: 0).coerceIn(1, 65535)
                entry.statSpa = (spaEdit.text.toString().toIntOrNull() ?: 0).coerceIn(1, 65535)
                entry.statSpd = (spdEdit.text.toString().toIntOrNull() ?: 0).coerceIn(1, 65535)
            }
        }

        if (isPartySlot) {
            sectionHeader("LIVE PARTY STATS OVERRIDE (UP TO 65535)")
            labelRow("Curr HP", curHpEdit)
            labelRow("Max HP", maxHpEdit)
            labelRow("Attack", atkEdit)
            labelRow("Defense", defEdit)
            labelRow("Speed", speEdit)
            labelRow("Sp. Atk", spaEdit)
            labelRow("Sp. Def", spdEdit)
            col.addView(MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = "Recalculate Stats from Level / IVs / EVs"
                setOnClickListener {
                    collectIntoEntry()
                    val calc = if (isGen12) GameData.calculateGen12Stats(entry) else GameData.calculateGen67Stats(entry, save.generation)
                    curHpEdit.setText(calc[0].toString())
                    maxHpEdit.setText(calc[0].toString())
                    atkEdit.setText(calc[1].toString())
                    defEdit.setText(calc[2].toString())
                    speEdit.setText(calc[3].toString())
                    spaEdit.setText(calc[4].toString())
                    spdEdit.setText(calc[5].toString())
                    Toast.makeText(context, "Stats recalculated!", Toast.LENGTH_SHORT).show()
                }
            })
        }

        // === Extra Slot Actions ===
        if (!TradeEvolutionEngine.isLoaded()) {
            try {
                val json = context.assets.open("pokeeditor/trade_evos.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
                TradeEvolutionEngine.loadFromJson(json)
            } catch (_: Exception) {
            }
        }
        val tradeRules = if (!initial.isEmpty) TradeEvolutionEngine.getRulesFor(entry.species, save.generation) else emptyList()
        if (tradeRules.isNotEmpty()) {
            col.addView(MaterialButton(context).apply {
                val targetNames = tradeRules.joinToString(" / ") { GameData.speciesName(it.toSpecies) }
                text = "⇄ Trade Evolve → $targetNames"
                setBackgroundColor(Color.parseColor("#2E7D32"))
                setTextColor(Color.WHITE)
                setOnClickListener {
                    collectIntoEntry()
                    val pickRule = { rule: com.poke3ds.editor.engine.TradeEvoRule ->
                        val hasItem = TradeEvolutionEngine.hasRequiredItem(entry, rule)
                        val evolved = TradeEvolutionEngine.evolvePokemonEntry(entry, rule, save.generation, consumeItem = hasItem)
                        entry.species = evolved.species
                        entry.form = evolved.form
                        entry.nickname = evolved.nickname
                        entry.isNicknamed = evolved.isNicknamed
                        entry.heldItem = evolved.heldItem
                        entry.ability = evolved.ability
                        entry.statHpCurrent = evolved.statHpCurrent
                        entry.statHpMax = evolved.statHpMax
                        entry.statAtk = evolved.statAtk
                        entry.statDef = evolved.statDef
                        entry.statSpe = evolved.statSpe
                        entry.statSpa = evolved.statSpa
                        entry.statSpd = evolved.statSpd
                        speciesBtn.text = "${GameData.speciesName(entry.species)} (#${entry.species})"
                        nicknameEdit.setText(entry.nickname)
                        itemBtn.text = "${GameData.itemName(entry.heldItem)} (#${entry.heldItem})"
                        if (save.generation >= 6) {
                            abilityIdEdit.setText(entry.ability.toString())
                            refreshAbilityInfo()
                        }
                        if (isPartySlot) {
                            curHpEdit.setText(entry.statHpCurrent.toString())
                            maxHpEdit.setText(entry.statHpMax.toString())
                            atkEdit.setText(entry.statAtk.toString())
                            defEdit.setText(entry.statDef.toString())
                            speEdit.setText(entry.statSpe.toString())
                            spaEdit.setText(entry.statSpa.toString())
                            spdEdit.setText(entry.statSpd.toString())
                        }
                        refreshPreview()
                        Toast.makeText(context, "Evolved into ${GameData.speciesName(entry.species)}! Tap Apply & SAVE.", Toast.LENGTH_SHORT).show()
                    }
                    if (tradeRules.size == 1) {
                        pickRule(tradeRules[0])
                    } else {
                        val labels = tradeRules.map { r ->
                            val req = if (r.requiredItem > 0) " (${r.requiredItemName})" else ""
                            "${GameData.speciesName(r.toSpecies)}$req"
                        }.toTypedArray()
                        MaterialAlertDialogBuilder(context)
                            .setTitle("Choose Trade Evolution")
                            .setItems(labels) { _, which -> pickRule(tradeRules[which]) }
                            .setNegativeButton(android.R.string.cancel, null)
                            .show()
                    }
                }
            })
        }

        val actionRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, px(12), 0, 0)
        }
        var dialogRef: androidx.appcompat.app.AlertDialog? = null
        if (onCloneToBox != null && !initial.isEmpty) {
            actionRow.addView(MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = "Clone→Box"
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    collectIntoEntry()
                    onCloneToBox(entry)
                    dialogRef?.dismiss()
                }
            })
        }
        if (onExportPkx != null && save.generation >= 6 && !initial.isEmpty) {
            actionRow.addView(MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = "Export .pk${save.generation}"
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = px(6) }
                setOnClickListener {
                    collectIntoEntry()
                    onExportPkx(entry)
                }
            })
        }
        if (onDelete != null && !initial.isEmpty) {
            actionRow.addView(MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = "Clear"
                setTextColor(Color.parseColor("#E53935"))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = px(6) }
                setOnClickListener {
                    onDelete()
                    dialogRef?.dismiss()
                }
            })
        }
        if (actionRow.childCount > 0) col.addView(actionRow)

        dialogRef = MaterialAlertDialogBuilder(context)
            .setTitle("Edit $slotLabel")
            .setView(rootScroll)
            .setPositiveButton("Apply") { _, _ ->
                collectIntoEntry()
                onSave(entry)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }
}
