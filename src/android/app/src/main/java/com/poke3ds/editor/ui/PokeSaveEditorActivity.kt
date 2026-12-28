// Poké3DS - Built-in Universal 3DS Pokémon Save Editor
// Licensed under GPLv2 or any later version (see license.txt)
package com.poke3ds.editor.ui

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.tabs.TabLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.poke3ds.editor.engine.BagItem
import com.poke3ds.editor.engine.GameData
import com.poke3ds.editor.engine.PokemonEntry
import com.poke3ds.editor.engine.PokemonGameCatalog
import com.poke3ds.editor.engine.PokemonSave
import com.poke3ds.editor.engine.SaveManager
import com.poke3ds.editor.engine.UniversalSave
import org.citra.citra_emu.R
import org.citra.citra_emu.utils.ThemeUtil
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class PokeSaveEditorActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_TITLE_ID = "extra_title_id"
        const val EXTRA_GAME_TITLE = "extra_game_title"
        const val EXTRA_FROM_EMULATION = "extra_from_emulation"
        const val RESULT_RESTART_GAME = 1001
    }

    private var targetTitleId: Long = 0L
    private var targetGameTitle: String = "Pokémon Save Editor"
    private var fromEmulation: Boolean = false

    private var activeDiscoveredSave: DiscoveredSave? = null
    private var activeExternalUri: Uri? = null
    private var activeExternalName: String = "main"
    private var activeSave: PokemonSave? = null
    private var originalBytes: ByteArray? = null

    private var currentBoxIndex: Int = 0
    private var currentPocketIndex: Int = 0
    private var currentTabIndex: Int = 0
    private var bagFilterQuery: String = ""
    private var pendingExportBytes: ByteArray? = null
    private var pendingTrainerApply: (() -> Unit)? = null
    private var suppressTabRender: Boolean = false
    private var allSavesHint: List<DiscoveredSave> = emptyList()

    private lateinit var toolbar: MaterialToolbar
    private lateinit var statusBanner: TextView
    private lateinit var tabLayout: TabLayout
    private lateinit var contentContainer: LinearLayout

    private val openExternalLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val bytes = SaveStorage.readUriBytes(this, uri)
                activeExternalUri = uri
                activeDiscoveredSave = null
                activeExternalName = uri.lastPathSegment?.substringAfterLast('/') ?: "main"
                loadBytesIntoEditor(bytes, targetTitleId, activeExternalName)
            } catch (e: Exception) {
                Toast.makeText(this, "Failed to open save: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private val exportDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri: Uri? ->
        val payload = pendingExportBytes ?: return@registerForActivityResult
        pendingExportBytes = null
        if (uri != null) {
            try {
                SaveStorage.writeUriBytes(this, uri, payload)
                Toast.makeText(this, "Exported successfully!", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this, "Export failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun px(dp: Int): Int = (dp * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeUtil.setTheme(this)
        super.onCreate(savedInstanceState)

        SaveStorage.ensureGameDataLoaded(this)

        targetTitleId = intent.getLongExtra(EXTRA_TITLE_ID, 0L)
        targetGameTitle = intent.getStringExtra(EXTRA_GAME_TITLE) ?: "Pokémon Save Editor"
        fromEmulation = intent.getBooleanExtra(EXTRA_FROM_EMULATION, false)

        buildRootLayout()
        discoverAndLoadInitialSave()
    }

    private fun buildRootLayout() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            fitsSystemWindows = true
        }

        toolbar = MaterialToolbar(this).apply {
            title = targetGameTitle
            subtitle = "Poké3DS Built-in Save Editor"
            setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
            setNavigationOnClickListener { finish() }
            setBackgroundColor(Color.parseColor("#B71C1C"))
            setTitleTextColor(Color.WHITE)
            setSubtitleTextColor(Color.parseColor("#FFCDD2"))
        }
        root.addView(toolbar)

        // Action strip (Switch Save, Open File, Backup, SAVE!)
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(px(8), px(6), px(8), px(6))
            setBackgroundColor(Color.parseColor("#1E1F26"))
        }
        fun barBtn(label: String, filled: Boolean = false, trailing: Boolean = false, onClick: () -> Unit) =
            MaterialButton(
                this,
                null,
                if (filled) com.google.android.material.R.attr.materialButtonStyle
                else com.google.android.material.R.attr.materialButtonOutlinedStyle
            ).apply {
                text = label
                textSize = 11f
                isSingleLine = true
                insetTop = 0
                insetBottom = 0
                minWidth = 0
                minimumWidth = 0
                setPadding(px(10), px(4), px(10), px(4))
                minimumHeight = px(34)
                minHeight = px(34)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { if (!trailing) marginEnd = px(6) }
                if (filled) {
                    setBackgroundColor(Color.parseColor("#E53935"))
                    setTextColor(Color.WHITE)
                } else {
                    setTextColor(Color.WHITE)
                }
                setOnClickListener { onClick() }
            }

        bar.addView(barBtn("Saves") { showSavePickerDialog() })
        bar.addView(barBtn("Open File") { openExternalLauncher.launch(arrayOf("*/*")) })
        bar.addView(barBtn("Backup") { createManualBackup() })
        bar.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        })
        bar.addView(barBtn("SAVE", filled = true, trailing = true) { saveChanges() })
        root.addView(bar)

        statusBanner = TextView(this).apply {
            textSize = 12f
            setPadding(px(12), px(6), px(12), px(6))
            setBackgroundColor(Color.parseColor("#2A2D38"))
            setTextColor(Color.parseColor("#E0E0E0"))
            text = "Scanning emulator saves…"
        }
        root.addView(statusBanner)

        tabLayout = TabLayout(this).apply {
            tabMode = TabLayout.MODE_FIXED
            setSelectedTabIndicatorColor(Color.parseColor("#E53935"))
            setTabTextColors(Color.parseColor("#B0BEC5"), Color.parseColor("#FFFFFF"))
            setBackgroundColor(Color.parseColor("#181920"))
            addTab(newTab().setText("Party"))
            addTab(newTab().setText("Boxes"))
            addTab(newTab().setText("Trainer"))
            addTab(newTab().setText("Bag"))
            addTab(newTab().setText("Tools"))
            addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
                override fun onTabSelected(tab: TabLayout.Tab) {
                    if (currentTabIndex == 2 && tab.position != 2) {
                        pendingTrainerApply?.invoke()
                        pendingTrainerApply = null
                    }
                    currentTabIndex = tab.position
                    if (!suppressTabRender) renderCurrentTab()
                }
                override fun onTabUnselected(tab: TabLayout.Tab) {}
                override fun onTabReselected(tab: TabLayout.Tab) {
                    if (!suppressTabRender) renderCurrentTab()
                }
            })
        }
        root.addView(tabLayout)

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        contentContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(12), px(10), px(12), px(28))
        }
        scroll.addView(contentContainer)
        root.addView(scroll)

        setContentView(root)
    }

    private fun selectTabQuietly(index: Int) {
        currentTabIndex = index
        suppressTabRender = true
        tabLayout.getTabAt(index)?.select()
        suppressTabRender = false
    }

    private fun discoverAndLoadInitialSave() {
        statusBanner.text = "Scanning emulator saves…"
        lifecycleScope.launch {
            val (found, allFound) = withContext(Dispatchers.IO) {
                val specific = SaveStorage.findSaves(this@PokeSaveEditorActivity, targetTitleId)
                val fallback = if (specific.isEmpty() && targetTitleId != 0L) {
                    SaveStorage.findSaves(this@PokeSaveEditorActivity, 0L)
                } else {
                    specific
                }
                specific to fallback
            }
            allSavesHint = allFound
            if (found.isNotEmpty()) {
                // Prefer mainline "main" or "sav.dat"
                val best = found.firstOrNull { it.fileName == "main" || it.fileName == "sav.dat" } ?: found.first()
                openDiscoveredSave(best)
            } else {
                activeSave = null
                pendingTrainerApply = null
                val cat = PokemonGameCatalog.findByTitleId(targetTitleId)
                statusBanner.text = if (targetTitleId != 0L) {
                    "No save found yet for ${cat?.name ?: targetGameTitle}. Save in-game once, tap 'Saves', or tap 'Open File'."
                } else {
                    "No saves detected yet in user folder. Tap 'Open File' to edit any .sav / main / sav.dat file."
                }
                selectTabQuietly(4)
                renderCurrentTab()
            }
        }
    }

    private fun showSavePickerDialog() {
        statusBanner.text = "Scanning emulator saves…"
        lifecycleScope.launch {
            val found = withContext(Dispatchers.IO) {
                SaveStorage.findSaves(this@PokeSaveEditorActivity, 0L)
            }
            allSavesHint = found
            if (found.isEmpty()) {
                statusBanner.text = "No emulator saves found in user folder."
                MaterialAlertDialogBuilder(this@PokeSaveEditorActivity)
                    .setTitle("No Emulator Saves Found")
                    .setMessage("Start a Pokémon game in Poké3DS and save inside the game first, or use 'Open File' to pick any save file directly.")
                    .setPositiveButton("Open File") { _, _ -> openExternalLauncher.launch(arrayOf("*/*")) }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
                return@launch
            }
            statusBanner.text = "Found ${found.size} save(s) in user folder."
            val labels = found.map { "[${it.badge}] ${it.gameName} — ${it.fileName} (${it.sizeBytes / 1024} KB)" }.toTypedArray()
            MaterialAlertDialogBuilder(this@PokeSaveEditorActivity)
                .setTitle("Select Emulator Save (${found.size})")
                .setItems(labels) { _, which ->
                    openDiscoveredSave(found[which])
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
    }

    private fun openDiscoveredSave(save: DiscoveredSave) {
        try {
            val bytes = SaveStorage.readBytes(this, save)
            activeDiscoveredSave = save
            activeExternalUri = null
            activeExternalName = save.fileName
            targetTitleId = save.titleId
            targetGameTitle = save.gameName
            loadBytesIntoEditor(bytes, save.titleId, save.fileName)
        } catch (e: Exception) {
            Toast.makeText(this, "Failed to read save: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun loadBytesIntoEditor(bytes: ByteArray, titleId: Long, fileName: String) {
        originalBytes = bytes.copyOf()
        pendingTrainerApply = null
        val sav = SaveManager.detectAndLoad(bytes, titleId, fileName)
        activeSave = sav
        currentBoxIndex = sav.trainer.currentBox.coerceIn(0, (sav.boxCount - 1).coerceAtLeast(0))
        currentPocketIndex = 0
        toolbar.title = if (sav.format.isMainline) sav.format.displayName else targetGameTitle
        toolbar.subtitle = "${sav.format.badge} • $fileName (${bytes.size / 1024} KB)"
        val chk = if (sav.isChecksumValid) "✓ Valid Checksum" else "⚠ Checksum will auto-fix on Save"
        statusBanner.text = "$chk  |  ${sav.notes}"
        selectTabQuietly(if (sav.supportsFullEditor) 0 else 4)
        renderCurrentTab()
    }

    private fun createManualBackup() {
        pendingTrainerApply?.invoke()
        val bytes = activeSave?.toFinalBytes() ?: originalBytes ?: run {
            Toast.makeText(this, "No save loaded.", Toast.LENGTH_SHORT).show()
            return
        }
        val bName = SaveStorage.createBackup(this, targetTitleId, activeExternalName, bytes)
        Toast.makeText(
            this,
            if (bName != null) "Backup created: $bName" else "Failed to create backup",
            Toast.LENGTH_SHORT
        ).show()
        if (currentTabIndex == 4) renderCurrentTab()
    }

    private fun saveChanges() {
        val sav = activeSave ?: run {
            Toast.makeText(this, "No save loaded to save.", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            // Automatically commit any edited fields on the Trainer tab before saving!
            pendingTrainerApply?.invoke()
            val outBytes = sav.toFinalBytes()
            val verify = SaveManager.detectAndLoad(outBytes, targetTitleId, activeExternalName)
            val chkNote = if (verify.supportsFullEditor && !verify.isChecksumValid) {
                " (warning: checksum check returned false)"
            } else {
                ""
            }
            val disc = activeDiscoveredSave
            val extUri = activeExternalUri
            val backupMsg = when {
                disc != null -> {
                    val b = SaveStorage.writeSaveWithBackup(this, disc, outBytes)
                    if (b != null) "Auto-backup: $b" else "Saved (${outBytes.size} bytes)"
                }
                extUri != null -> {
                    val b = SaveStorage.createBackup(this, targetTitleId, activeExternalName, originalBytes ?: outBytes)
                    SaveStorage.writeUriBytes(this, extUri, outBytes)
                    if (b != null) "Auto-backup: $b" else "Saved external file"
                }
                else -> {
                    pendingExportBytes = outBytes
                    exportDocumentLauncher.launch(activeExternalName)
                    return
                }
            }
            originalBytes = outBytes.copyOf()
            statusBanner.text = "✓ Saved & signed ${outBytes.size / 1024} KB$chkNote! ($backupMsg)"

            if (fromEmulation) {
                MaterialAlertDialogBuilder(this)
                    .setTitle("Save Applied!")
                    .setMessage("Your edited save has been written and re-signed with valid checksums.\n\nRestart the game now so the emulator loads the new save?")
                    .setPositiveButton("Restart Game") { _, _ ->
                        setResult(RESULT_RESTART_GAME)
                        finish()
                    }
                    .setNegativeButton("Keep Editing", null)
                    .show()
            } else {
                Toast.makeText(this, "Saved! $backupMsg", Toast.LENGTH_LONG).show()
            }
        } catch (e: Exception) {
            MaterialAlertDialogBuilder(this)
                .setTitle("Save Error")
                .setMessage(e.message ?: e.toString())
                .setPositiveButton(android.R.string.ok, null)
                .show()
        }
    }

    private fun renderCurrentTab() {
        contentContainer.removeAllViews()
        if (currentTabIndex != 2) pendingTrainerApply = null
        val sav = activeSave
        if (sav == null) {
            contentContainer.addView(TextView(this).apply {
                text = "Load a save file using 'Saves' (from your emulator SDMC folder) or 'Open File' to start editing."
                textSize = 15f
                setPadding(px(8), px(20), px(8), px(12))
            })
            if (allSavesHint.isNotEmpty()) {
                contentContainer.addView(MaterialButton(this).apply {
                    text = "Browse Detected Saves (${allSavesHint.size})"
                    setBackgroundColor(Color.parseColor("#E53935"))
                    setTextColor(Color.WHITE)
                    setOnClickListener { showSavePickerDialog() }
                })
            }
            return
        }
        when (currentTabIndex) {
            0 -> renderPartyTab(sav)
            1 -> renderBoxesTab(sav)
            2 -> renderTrainerTab(sav)
            3 -> renderBagTab(sav)
            4 -> renderToolsTab(sav)
        }
    }

    private fun requireMainlineMsg(sav: PokemonSave): Boolean {
        if (sav.supportsFullEditor) return false
        contentContainer.addView(infoCard(
            "Universal / Spinoff Save Mode",
            "${sav.notes}\n\nOpen the 'Tools' tab to scan values (Money, Diamonds, Coins, Hearts), run a Two-Save Diff Finder against a backup, or inspect & patch raw hex offsets."
        ))
        return true
    }

    private fun infoCard(title: String, body: String): MaterialCardView = MaterialCardView(this).apply {
        radius = px(12).toFloat()
        setContentPadding(px(14), px(12), px(14), px(12))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = px(10) }
        addView(LinearLayout(this@PokeSaveEditorActivity).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(this@PokeSaveEditorActivity).apply {
                text = title
                textSize = 15f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(Color.parseColor("#E53935"))
            })
            addView(TextView(this@PokeSaveEditorActivity).apply {
                text = body
                textSize = 13f
                setPadding(0, px(4), 0, 0)
            })
        })
    }

    // ==================== TAB 1: PARTY ====================
    private fun renderPartyTab(sav: PokemonSave) {
        if (requireMainlineMsg(sav)) return
        val party = sav.getParty()
        party.forEachIndexed { i, p ->
            val card = MaterialCardView(this).apply {
                radius = px(12).toFloat()
                setContentPadding(px(10), px(8), px(10), px(8))
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = px(8) }
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val img = ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams(px(56), px(56))
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            if (!p.isEmpty && p.species > 0) {
                val bmp = SaveStorage.loadPokemonSprite(this, p.species, p.isShiny)
                if (bmp != null) img.setImageBitmap(bmp)
                else img.setImageResource(R.drawable.ic_pokeball_small)
            } else {
                img.setImageResource(R.drawable.ic_pokeball_small)
                img.alpha = 0.25f
            }
            val meta = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setPadding(px(12), 0, 0, 0)
            }
            if (p.isEmpty || p.species <= 0) {
                meta.addView(TextView(this).apply {
                    text = "Slot ${i + 1}: Empty — Tap to Add Pokémon"
                    textSize = 14f
                })
            } else {
                val spName = GameData.speciesName(p.species)
                val star = if (p.isShiny) " ★" else ""
                meta.addView(TextView(this).apply {
                    text = "${p.nickname.ifBlank { spName }}$star  Lv.${p.level}"
                    textSize = 15f
                    setTypeface(typeface, Typeface.BOLD)
                })
                val held = if (p.heldItem > 0) " • @${GameData.itemName(p.heldItem)}" else ""
                val ab = if (sav.generation >= 6) " • ${GameData.abilityName(p.ability)}" else ""
                meta.addView(TextView(this).apply {
                    text = "$spName$ab$held"
                    textSize = 12f
                })
                val ivSum = p.ivs.sum()
                val evSum = p.evs.sum()
                meta.addView(TextView(this).apply {
                    text = "IVs: ${p.ivs.joinToString("/")} ($ivSum)  |  EVs: $evSum"
                    textSize = 11f
                    setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant, Color.GRAY))
                })
            }
            row.addView(img)
            row.addView(meta)
            card.addView(row)
            card.setOnClickListener {
                PokemonDetailDialog.show(
                    context = this,
                    save = sav,
                    initial = p,
                    isPartySlot = true,
                    slotLabel = "Party #${i + 1}",
                    onSave = { updated ->
                        sav.setPartySlot(i, updated)
                        renderCurrentTab()
                    },
                    onCloneToBox = { cloned -> cloneToFirstEmptyBox(sav, cloned) },
                    onDelete = {
                        sav.setPartySlot(i, PokemonEntry(isEmpty = true, generation = sav.generation))
                        renderCurrentTab()
                    },
                    onExportPkx = { entry ->
                        pendingExportBytes = sav.exportPokemonBytes(entry, isParty = false)
                        exportDocumentLauncher.launch("${GameData.speciesName(entry.species)}.pk${sav.generation}")
                    }
                )
            }
            contentContainer.addView(card)
        }
    }

    private fun cloneToFirstEmptyBox(sav: PokemonSave, entry: PokemonEntry) {
        for (b in 0 until sav.boxCount) {
            val slots = sav.getBox(b)
            for (s in slots.indices) {
                if (slots[s].isEmpty || slots[s].species <= 0) {
                    sav.setBoxSlot(b, s, entry.copyEntry())
                    Toast.makeText(this, "Cloned to Box ${b + 1}, Slot ${s + 1}!", Toast.LENGTH_SHORT).show()
                    return
                }
            }
        }
        Toast.makeText(this, "No empty PC Box slot found!", Toast.LENGTH_SHORT).show()
    }

    // ==================== TAB 2: PC BOXES ====================
    private fun renderBoxesTab(sav: PokemonSave) {
        if (requireMainlineMsg(sav)) return
        val navRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, px(8))
        }
        val prevBtn = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "◀"
            setOnClickListener {
                currentBoxIndex = if (currentBoxIndex > 0) currentBoxIndex - 1 else sav.boxCount - 1
                renderCurrentTab()
            }
        }
        val titleBtn = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "Box ${currentBoxIndex + 1} / ${sav.boxCount}"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = px(8); marginEnd = px(8)
            }
            setOnClickListener {
                val names = (1..sav.boxCount).map { "Box $it" }.toTypedArray()
                MaterialAlertDialogBuilder(this@PokeSaveEditorActivity)
                    .setTitle("Jump to Box")
                    .setItems(names) { _, which ->
                        currentBoxIndex = which
                        renderCurrentTab()
                    }.show()
            }
        }
        val nextBtn = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "▶"
            setOnClickListener {
                currentBoxIndex = (currentBoxIndex + 1) % sav.boxCount
                renderCurrentTab()
            }
        }
        navRow.addView(prevBtn)
        navRow.addView(titleBtn)
        navRow.addView(nextBtn)
        contentContainer.addView(navRow)

        val cols = if (sav.boxSlotCount == 20) 5 else 6
        val grid = GridLayout(this).apply {
            columnCount = cols
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        val slots = sav.getBox(currentBoxIndex)
        val cellSize = ((resources.displayMetrics.widthPixels - px(32)) / cols) - px(4)
        slots.forEachIndexed { idx, p ->
            val cell = MaterialCardView(this).apply {
                radius = px(8).toFloat()
                isClickable = true
                isFocusable = true
                layoutParams = GridLayout.LayoutParams().apply {
                    width = cellSize
                    height = cellSize
                    setMargins(px(2), px(2), px(2), px(2))
                }
            }
            val inner = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
            val img = ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams(cellSize - px(16), cellSize - px(22))
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            val lbl = TextView(this).apply {
                textSize = 9f
                gravity = Gravity.CENTER
                maxLines = 1
            }
            if (!p.isEmpty && p.species > 0) {
                val bmp = SaveStorage.loadPokemonSprite(this, p.species, p.isShiny)
                if (bmp != null) img.setImageBitmap(bmp)
                else img.setImageResource(R.drawable.ic_pokeball_small)
                lbl.text = (if (p.isShiny) "★" else "") + "L${p.level}"
            } else {
                lbl.text = "+"
                lbl.alpha = 0.4f
            }
            inner.addView(img)
            inner.addView(lbl)
            cell.addView(inner)
            cell.setOnClickListener {
                PokemonDetailDialog.show(
                    context = this,
                    save = sav,
                    initial = p,
                    isPartySlot = false,
                    slotLabel = "Box ${currentBoxIndex + 1} #${idx + 1}",
                    onSave = { updated ->
                        sav.setBoxSlot(currentBoxIndex, idx, updated)
                        renderCurrentTab()
                    },
                    onCloneToBox = { cloned ->
                        cloneToFirstEmptyBox(sav, cloned)
                        renderCurrentTab()
                    },
                    onDelete = {
                        sav.setBoxSlot(currentBoxIndex, idx, PokemonEntry(isEmpty = true, generation = sav.generation))
                        renderCurrentTab()
                    },
                    onExportPkx = { entry ->
                        pendingExportBytes = sav.exportPokemonBytes(entry, isParty = false)
                        exportDocumentLauncher.launch("${GameData.speciesName(entry.species)}.pk${sav.generation}")
                    }
                )
            }
            grid.addView(cell)
        }
        contentContainer.addView(grid)
    }

    // ==================== TAB 3: TRAINER ====================
    private fun renderTrainerTab(sav: PokemonSave) {
        if (requireMainlineMsg(sav)) return
        val t = sav.trainer
        fun fieldRow(label: String, edit: EditText, extraBtnLabel: String? = null, onExtra: (() -> Unit)? = null) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, px(4), 0, px(4))
            }
            row.addView(TextView(this).apply {
                text = label
                layoutParams = LinearLayout.LayoutParams(px(110), ViewGroup.LayoutParams.WRAP_CONTENT)
            })
            edit.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            row.addView(edit)
            if (extraBtnLabel != null && onExtra != null) {
                row.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                    text = extraBtnLabel
                    textSize = 11f
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        marginStart = px(6)
                    }
                    setOnClickListener { onExtra() }
                })
            }
            contentContainer.addView(row)
        }

        val nameEdit = EditText(this).apply { setText(t.name); isSingleLine = true }
        val tidEdit = EditText(this).apply { setText(t.tid.toString()); inputType = InputType.TYPE_CLASS_NUMBER }
        val sidEdit = EditText(this).apply { setText(t.sid.toString()); inputType = InputType.TYPE_CLASS_NUMBER }
        val moneyMax = if (sav.generation >= 6) 9_999_999 else 999_999
        val moneyEdit = EditText(this).apply { setText(t.money.toString()); inputType = InputType.TYPE_CLASS_NUMBER }
        val bpEdit = EditText(this).apply { setText(t.bp.toString()); inputType = InputType.TYPE_CLASS_NUMBER }
        val hrEdit = EditText(this).apply { setText(t.playedHours.toString()); inputType = InputType.TYPE_CLASS_NUMBER }
        val minEdit = EditText(this).apply { setText(t.playedMinutes.toString()); inputType = InputType.TYPE_CLASS_NUMBER }
        val secEdit = EditText(this).apply { setText(t.playedSeconds.toString()); inputType = InputType.TYPE_CLASS_NUMBER }

        fieldRow("Trainer Name", nameEdit)
        fieldRow("TID", tidEdit)
        if (sav.generation >= 6) {
            fieldRow("SID", sidEdit)
            if (sav.generation >= 7) {
                contentContainer.addView(TextView(this).apply {
                    text = "G7 Display ID: ${String.format("%06d", t.g7Tid)}"
                    textSize = 12f
                    setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurfaceVariant, Color.GRAY))
                })
            }
        }
        fieldRow("Money", moneyEdit, "MAX") { moneyEdit.setText(moneyMax.toString()) }
        if (sav.generation >= 6) {
            fieldRow("Battle Points", bpEdit, "MAX") { bpEdit.setText("9999") }
        }
        fieldRow("Hours", hrEdit)
        fieldRow("Minutes", minEdit)
        fieldRow("Seconds", secEdit)

        val badgeLabel = if (sav.generation >= 7) "Island Stamps (${t.maxBadgesBits})" else "Gym Badges (${t.maxBadgesBits})"
        contentContainer.addView(TextView(this).apply {
            text = badgeLabel
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, px(14), 0, px(4))
        })
        val badgeChecks = Array(t.maxBadgesBits) { bit ->
            CheckBox(this).apply {
                text = "#${bit + 1}"
                isChecked = ((t.badgesOrStamps ushr bit) and 1) != 0
            }
        }
        val badgeGrid = GridLayout(this).apply { columnCount = 4 }
        badgeChecks.forEach { badgeGrid.addView(it) }
        contentContainer.addView(badgeGrid)

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, px(10), 0, 0)
        }
        actions.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "Unlock All Badges / Stamps"
            setOnClickListener { badgeChecks.forEach { it.isChecked = true } }
        })
        actions.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "Unlock Full Pokédex (All Seen & Caught)"
            setOnClickListener {
                sav.unlockAllPokedex()
                Toast.makeText(this@PokeSaveEditorActivity, "All Pokédex entries unlocked! Tap SAVE to write.", Toast.LENGTH_SHORT).show()
            }
        })
        val applyTrainerFields: () -> Unit = {
            t.name = nameEdit.text.toString().ifBlank { "RED" }
            t.tid = (tidEdit.text.toString().toIntOrNull() ?: t.tid).coerceIn(0, 65535)
            t.sid = (sidEdit.text.toString().toIntOrNull() ?: t.sid).coerceIn(0, 65535)
            t.money = (moneyEdit.text.toString().toIntOrNull() ?: t.money).coerceIn(0, moneyMax)
            t.bp = (bpEdit.text.toString().toIntOrNull() ?: t.bp).coerceIn(0, 9999)
            t.playedHours = (hrEdit.text.toString().toIntOrNull() ?: t.playedHours).coerceIn(0, 999)
            t.playedMinutes = (minEdit.text.toString().toIntOrNull() ?: t.playedMinutes).coerceIn(0, 59)
            t.playedSeconds = (secEdit.text.toString().toIntOrNull() ?: t.playedSeconds).coerceIn(0, 59)
            var mask = 0
            badgeChecks.forEachIndexed { idx, cb -> if (cb.isChecked) mask = mask or (1 shl idx) }
            t.badgesOrStamps = mask
        }
        pendingTrainerApply = applyTrainerFields

        actions.addView(MaterialButton(this).apply {
            text = "Apply Trainer Fields"
            setBackgroundColor(Color.parseColor("#E53935"))
            setTextColor(Color.WHITE)
            setOnClickListener {
                applyTrainerFields()
                Toast.makeText(this@PokeSaveEditorActivity, "Trainer updated! Tap SAVE to commit to file.", Toast.LENGTH_SHORT).show()
            }
        })
        contentContainer.addView(actions)
    }

    // ==================== TAB 4: BAG ====================
    private fun renderBagTab(sav: PokemonSave) {
        if (requireMainlineMsg(sav)) return
        if (sav.pockets.isEmpty()) return

        val chipGroup = ChipGroup(this).apply { isSingleSelection = true }
        sav.pockets.forEachIndexed { idx, pocket ->
            chipGroup.addView(Chip(this).apply {
                text = "${pocket.name} (${pocket.items.size})"
                isCheckable = true
                isChecked = idx == currentPocketIndex
                setOnClickListener {
                    currentPocketIndex = idx
                    renderCurrentTab()
                }
            })
        }
        contentContainer.addView(chipGroup)

        val pocket = sav.pockets[currentPocketIndex.coerceIn(0, sav.pockets.lastIndex)]
        val topBtns = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, px(8), 0, px(8))
        }
        topBtns.addView(MaterialButton(this).apply {
            text = "+ Add Item"
            setBackgroundColor(Color.parseColor("#E53935"))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                val maxItem = if (sav.generation >= 7) 959 else if (sav.generation == 6) 717 else 254
                val opts = (1..maxItem).map { SearchablePickerDialog.Option(it, GameData.itemName(it)) }
                SearchablePickerDialog.show(this@PokeSaveEditorActivity, "Add Item to ${pocket.name}", opts) { opt ->
                    if (pocket.items.size >= pocket.capacity) {
                        Toast.makeText(this@PokeSaveEditorActivity, "Pocket is full!", Toast.LENGTH_SHORT).show()
                    } else {
                        pocket.items.add(BagItem(opt.id, pocket.maxCount.coerceAtMost(99)))
                        renderCurrentTab()
                    }
                }
            }
        })
        topBtns.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "Max All Qty (${pocket.maxCount})"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = px(8) }
            setOnClickListener {
                pocket.items.forEach { it.count = pocket.maxCount }
                renderCurrentTab()
            }
        })
        contentContainer.addView(topBtns)

        val filterEdit = EditText(this).apply {
            hint = "Filter items in ${pocket.name}…"
            setText(bagFilterQuery)
            isSingleLine = true
        }
        contentContainer.addView(filterEdit)
        val listHost = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        contentContainer.addView(listHost)

        fun rebuildList(q: String) {
            listHost.removeAllViews()
            val ql = q.trim().lowercase()
            pocket.items.forEachIndexed { idx, item ->
                val name = GameData.itemName(item.itemId)
                if (ql.isNotEmpty() && !name.lowercase().contains(ql) && !item.itemId.toString().contains(ql)) return@forEachIndexed
                val card = MaterialCardView(this).apply {
                    radius = px(8).toFloat()
                    setContentPadding(px(10), px(6), px(10), px(6))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = px(5) }
                }
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                row.addView(TextView(this).apply {
                    text = "$name (#${item.itemId})"
                    textSize = 14f
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                row.addView(TextView(this).apply {
                    text = "×${item.count}"
                    textSize = 14f
                    setTypeface(typeface, Typeface.BOLD)
                    setPadding(px(8), 0, px(8), 0)
                })
                row.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                    text = "Edit"
                    textSize = 11f
                    setOnClickListener {
                        val qtyInput = EditText(this@PokeSaveEditorActivity).apply {
                            setText(item.count.toString())
                            inputType = InputType.TYPE_CLASS_NUMBER
                        }
                        MaterialAlertDialogBuilder(this@PokeSaveEditorActivity)
                            .setTitle("$name Quantity (1–${pocket.maxCount})")
                            .setView(qtyInput)
                            .setPositiveButton("Set") { _, _ ->
                                val qNew = qtyInput.text.toString().toIntOrNull() ?: item.count
                                if (qNew <= 0) pocket.items.removeAt(idx)
                                else item.count = qNew.coerceIn(1, pocket.maxCount)
                                renderCurrentTab()
                            }
                            .setNeutralButton("Delete") { _, _ ->
                                pocket.items.removeAt(idx)
                                renderCurrentTab()
                            }
                            .setNegativeButton(android.R.string.cancel, null)
                            .show()
                    }
                })
                card.addView(row)
                listHost.addView(card)
            }
            if (listHost.childCount == 0) {
                listHost.addView(TextView(this).apply {
                    text = "No items in this pocket yet — tap '+ Add Item' above."
                    textSize = 13f
                    setPadding(px(4), px(12), px(4), px(12))
                })
            }
        }
        rebuildList(bagFilterQuery)
        filterEdit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                bagFilterQuery = s?.toString().orEmpty()
                rebuildList(bagFilterQuery)
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    // ==================== TAB 5: TOOLS (BACKUPS / SCANNER / DIFF / HEX) ====================
    private fun renderToolsTab(sav: PokemonSave) {
        val universal = UniversalSave(sav.data, sav.notes)

        // 1. Export raw save
        contentContainer.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "Export Raw Save Copy (${activeExternalName})"
            setOnClickListener {
                pendingExportBytes = sav.toFinalBytes()
                exportDocumentLauncher.launch(activeExternalName)
            }
        })

        // 2. Value Scanner (works on EVERY 3DS Pokémon game including all spinoffs!)
        val scanCard = infoCard(
            "Universal Value Scanner (Any 3DS Pokémon Game)",
            "Search your current Money, Poké Diamonds, Coins, Picrites, or Trainer Name inside the raw save bytes, then patch it cleanly."
        )
        contentContainer.addView(scanCard)

        val scanInput = EditText(this).apply { hint = "Enter number (e.g. 5000) or text" }
        contentContainer.addView(scanInput)
        val resultText = TextView(this).apply {
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setPadding(0, px(6), 0, px(6))
        }
        val scanRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        scanRow.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "Scan u32"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                val v = scanInput.text.toString().trim().toLongOrNull() ?: return@setOnClickListener
                val hits = universal.scanUInt32LE(v, 30)
                resultText.text = if (hits.isEmpty()) "No u32 LE matches for $v"
                else hits.joinToString("\n") { String.format("0x%06X  →  %s", it.offset, it.valueLabel) }
            }
        })
        scanRow.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "Scan u16"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = px(4) }
            setOnClickListener {
                val v = scanInput.text.toString().trim().toIntOrNull() ?: return@setOnClickListener
                val hits = universal.scanUInt16LE(v, 30)
                resultText.text = if (hits.isEmpty()) "No u16 LE matches for $v"
                else hits.joinToString("\n") { String.format("0x%06X  →  %s", it.offset, it.valueLabel) }
            }
        })
        scanRow.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "Scan Text"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = px(4) }
            setOnClickListener {
                val t = scanInput.text.toString()
                val hits = universal.scanUtf16LE(t, 15) + universal.scanAscii(t, 15)
                resultText.text = if (hits.isEmpty()) "No text matches for \"$t\""
                else hits.joinToString("\n") { String.format("0x%06X  →  %s", it.offset, it.valueLabel) }
            }
        })
        contentContainer.addView(scanRow)
        contentContainer.addView(resultText)

        // 3. Raw Hex Inspector & Patcher
        contentContainer.addView(TextView(this).apply {
            text = "Raw Offset Inspector & Patcher"
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, px(14), 0, px(4))
        })
        val offEdit = EditText(this).apply { hint = "Hex offset (e.g. 0x4208)"; setText("0x0") }
        val valEdit = EditText(this).apply { hint = "New decimal value (u8 / u16 / u32)" }
        val hexOut = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 11f
            setPadding(px(8), px(6), px(8), px(6))
            setBackgroundColor(Color.parseColor("#111218"))
            setTextColor(Color.parseColor("#80CBC4"))
            text = universal.readHexPreview(0, 64)
        }
        fun parseHex(s: String): Int = s.trim().removePrefix("0x").removePrefix("0X").toIntOrNull(16) ?: 0
        contentContainer.addView(offEdit)
        contentContainer.addView(valEdit)
        val patchRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        patchRow.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "View"
            setOnClickListener { hexOut.text = universal.readHexPreview(parseHex(offEdit.text.toString()), 64) }
        })
        patchRow.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "Patch u8"
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = px(4) }
            setOnClickListener {
                val o = parseHex(offEdit.text.toString())
                val v = valEdit.text.toString().toIntOrNull() ?: return@setOnClickListener
                universal.patchByte(o, v)
                // Re-sync structured trainer/bag fields from patched raw bytes so SAVE preserves the patch
                activeSave = SaveManager.detectAndLoad(sav.data, targetTitleId, activeExternalName)
                hexOut.text = universal.readHexPreview(o, 64)
                Toast.makeText(this@PokeSaveEditorActivity, "Patched u8 at 0x${o.toString(16)}", Toast.LENGTH_SHORT).show()
            }
        })
        patchRow.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "Patch u32"
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = px(4) }
            setOnClickListener {
                val o = parseHex(offEdit.text.toString())
                val v = valEdit.text.toString().toLongOrNull() ?: return@setOnClickListener
                universal.patchU32LE(o, v)
                activeSave = SaveManager.detectAndLoad(sav.data, targetTitleId, activeExternalName)
                hexOut.text = universal.readHexPreview(o, 64)
                Toast.makeText(this@PokeSaveEditorActivity, "Patched u32 LE at 0x${o.toString(16)}", Toast.LENGTH_SHORT).show()
            }
        })
        contentContainer.addView(patchRow)
        contentContainer.addView(hexOut)

        // 4. Backups & Two-Save Diff Finder
        contentContainer.addView(TextView(this).apply {
            text = "Backups & Two-Save Diff Finder"
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, px(14), 0, px(4))
        })
        val backups = SaveStorage.listBackups(this, targetTitleId)
        if (backups.isEmpty()) {
            contentContainer.addView(TextView(this).apply {
                text = "No backups saved yet. Saving automatically creates a timestamped backup — or tap 'Backup' above."
                textSize = 12f
            })
        } else {
            val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
            backups.forEach { b ->
                val card = MaterialCardView(this).apply {
                    radius = px(8).toFloat()
                    setContentPadding(px(10), px(6), px(10), px(6))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = px(6) }
                }
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                row.addView(TextView(this).apply {
                    text = "${b.name}\n${fmt.format(Date(b.timestampMs))} • ${b.sizeBytes / 1024} KB"
                    textSize = 11f
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                row.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                    text = "Diff"
                    textSize = 11f
                    setOnClickListener {
                        val bBytes = b.file?.readBytes() ?: return@setOnClickListener
                        val diffs = universal.diffAgainst(bBytes, 120)
                        val msg = if (diffs.isEmpty()) "No byte differences vs ${b.name}."
                        else diffs.joinToString("\n") {
                            String.format("0x%06X:  %02X  →  %02X", it.offset, it.oldByte, it.newByte)
                        }
                        MaterialAlertDialogBuilder(this@PokeSaveEditorActivity)
                            .setTitle("Diff vs ${b.name} (${diffs.size}+ bytes)")
                            .setMessage(msg)
                            .setPositiveButton(android.R.string.ok, null)
                            .show()
                    }
                })
                row.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                    text = "Restore"
                    textSize = 11f
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = px(4) }
                    setOnClickListener {
                        val bBytes = b.file?.readBytes() ?: return@setOnClickListener
                        loadBytesIntoEditor(bBytes, targetTitleId, activeExternalName)
                        Toast.makeText(this@PokeSaveEditorActivity, "Restored in memory — tap SAVE to write.", Toast.LENGTH_SHORT).show()
                    }
                })
                card.addView(row)
                contentContainer.addView(card)
            }
        }
    }
}
