// Poké3DS - Built-in Universal 3DS Pokémon Save Editor
// Licensed under GPLv2 or any later version (see license.txt)
package com.poke3ds.editor.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Environment
import android.util.LruCache
import androidx.documentfile.provider.DocumentFile
import com.poke3ds.editor.engine.GameData
import com.poke3ds.editor.engine.PokemonGameCatalog
import com.poke3ds.editor.engine.SaveManager
import org.citra.citra_emu.utils.PermissionsHandler
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DiscoveredSave(
    val titleId: Long,
    val gameName: String,
    val badge: String,
    val fileName: String,
    val sizeBytes: Long,
    val file: File? = null,
    val documentUri: Uri? = null,
    val relativeDir: String = ""
) {
    val key: String get() = "${String.format("%016X", titleId)}_$fileName"
}

data class BackupRecord(
    val name: String,
    val sizeBytes: Long,
    val timestampMs: Long,
    val file: File? = null,
    val documentUri: Uri? = null
)

object SaveStorage {
    private const val BACKUP_DIR_NAME = "poke3ds_backups"

    private val spriteCache = object : LruCache<String, Bitmap>(160) {}

    fun ensureGameDataLoaded(context: Context) {
        if (!GameData.isLoaded()) {
            val json = context.assets.open("pokeeditor/gamedata.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
            GameData.loadFromJson(json)
        }
    }

    fun loadPokemonSprite(context: Context, species: Int, shiny: Boolean): Bitmap? {
        if (species <= 0) return null
        val key = "${if (shiny) "s" else "r"}_$species"
        spriteCache.get(key)?.let { return it }
        val folder = if (shiny) "shiny" else "regular"
        val paths = listOf(
            "sprites/pokemon/$folder/$species.png",
            "sprites/pokemon/regular/$species.png"
        )
        for (path in paths) {
            try {
                context.assets.open(path).use { stream ->
                    val opts = BitmapFactory.Options().apply { inScaled = false }
                    val bmp = BitmapFactory.decodeStream(stream, null, opts)
                    if (bmp != null) {
                        spriteCache.put(key, bmp)
                        return bmp
                    }
                }
            } catch (_: Exception) {
            }
        }
        return null
    }

    /**
     * Best-effort conversion of a primary ExternalStorageProvider tree URI into a direct File
     * path (way faster and more reliable than deep SAF DocumentFile traversal when permitted).
     */
    private fun resolveDirectRootDir(rootUri: Uri): File? {
        return try {
            val docId = Uri.decode(rootUri.lastPathSegment ?: return null)
            if (docId.startsWith("primary:")) {
                val rel = docId.removePrefix("primary:").trimStart('/')
                val candidate = if (rel.isEmpty()) {
                    Environment.getExternalStorageDirectory()
                } else {
                    File(Environment.getExternalStorageDirectory(), rel)
                }
                if (candidate.exists() && candidate.isDirectory && candidate.canRead()) candidate else null
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Scans the emulator's SDMC user folder for ALL saves belonging to a given titleId,
     * OR (when titleId == 0) discovers every game save currently on the virtual SD card!
     */
    fun findSaves(context: Context, titleId: Long = 0L): List<DiscoveredSave> {
        val out = mutableListOf<DiscoveredSave>()
        val rootUri = PermissionsHandler.citraDirectory
        if (rootUri.toString().isEmpty()) return out

        val directRoot = resolveDirectRootDir(rootUri)
        if (directRoot != null) {
            if (titleId != 0L) {
                collectSavesFromFile(directRoot, titleId, out)
            } else {
                val titleBase = File(
                    directRoot,
                    "sdmc/Nintendo 3DS/00000000000000000000000000000000/00000000000000000000000000000000/title/00040000"
                )
                titleBase.listFiles()?.forEach { lowDir ->
                    if (lowDir.isDirectory) {
                        val lowHex = lowDir.name.lowercase(Locale.US)
                        val parsed = ("00040000$lowHex").toULongOrNull(16)?.toLong() ?: return@forEach
                        collectSavesFromFile(directRoot, parsed, out)
                    }
                }
            }
        }

        // Fall back to SAF DocumentFile traversal if direct path yielded nothing (or is inaccessible).
        if (out.isEmpty()) {
            val rootDoc = DocumentFile.fromTreeUri(context, rootUri)
            if (rootDoc != null && rootDoc.exists() && rootDoc.isDirectory) {
                if (titleId != 0L) {
                    collectSavesFromDoc(rootDoc, titleId, out)
                } else {
                    val titleBase = navigateDoc(
                        rootDoc,
                        listOf("sdmc", "Nintendo 3DS", "00000000000000000000000000000000", "00000000000000000000000000000000", "title", "00040000")
                    )
                    titleBase?.listFiles()?.forEach { lowDir ->
                        if (lowDir.isDirectory) {
                            val lowHex = lowDir.name?.lowercase(Locale.US) ?: return@forEach
                            val parsed = ("00040000$lowHex").toULongOrNull(16)?.toLong() ?: return@forEach
                            collectSavesFromDoc(rootDoc, parsed, out)
                        }
                    }
                }
            }
        }

        // Sort Pokémon mainline saves first, then VC, then spinoffs, then other
        return out.sortedWith(compareBy(
            { val e = PokemonGameCatalog.findByTitleId(it.titleId); when { e?.defaultFormat?.isMainline == true -> 0; e != null -> 1; else -> 2 } },
            { it.gameName },
            { it.fileName }
        ))
    }

    private fun collectSavesFromFile(rootDir: File, titleId: Long, out: MutableList<DiscoveredSave>) {
        val rel = SaveManager.relativeSaveDir(titleId)
        val saveDir = findCaseInsensitivePath(rootDir, rel.split("/"))
        val cat = PokemonGameCatalog.findByTitleId(titleId)
        val gameName = cat?.name ?: String.format("Title %016X", titleId)
        val badge = cat?.badge ?: "SAVE"

        saveDir?.listFiles()?.forEach { f ->
            if (f.isFile && !f.name.endsWith(".bak", ignoreCase = true) && f.length() > 0L) {
                out.add(
                    DiscoveredSave(
                        titleId = titleId,
                        gameName = gameName,
                        badge = badge,
                        fileName = f.name,
                        sizeBytes = f.length(),
                        file = f,
                        relativeDir = rel
                    )
                )
            }
        }

        val extRel = SaveManager.relativeExtDataDir(titleId)
        val extDir = findCaseInsensitivePath(rootDir, extRel.split("/"))
        extDir?.listFiles()?.forEach { f ->
            if (f.isFile && f.length() > 0L && !f.name.endsWith(".bak", ignoreCase = true)) {
                out.add(
                    DiscoveredSave(
                        titleId = titleId,
                        gameName = "$gameName (ExtData)",
                        badge = "EXT",
                        fileName = f.name,
                        sizeBytes = f.length(),
                        file = f,
                        relativeDir = extRel
                    )
                )
            }
        }
    }

    private fun findCaseInsensitivePath(root: File, segments: List<String>): File? {
        var cur = root
        for (seg in segments) {
            if (seg.isBlank()) continue
            val direct = File(cur, seg)
            cur = if (direct.exists()) {
                direct
            } else {
                cur.listFiles()?.firstOrNull { it.name.equals(seg, ignoreCase = true) } ?: return null
            }
        }
        return if (cur.exists()) cur else null
    }

    private fun collectSavesFromDoc(rootDoc: DocumentFile, titleId: Long, out: MutableList<DiscoveredSave>) {
        val rel = SaveManager.relativeSaveDir(titleId)
        val saveDir = navigateDoc(rootDoc, rel.split("/"))
        val cat = PokemonGameCatalog.findByTitleId(titleId)
        val gameName = cat?.name ?: String.format("Title %016X", titleId)
        val badge = cat?.badge ?: "SAVE"

        saveDir?.listFiles()?.forEach { f ->
            val name = f.name ?: return@forEach
            if (f.isFile && !name.endsWith(".bak", ignoreCase = true) && f.length() > 0L) {
                out.add(
                    DiscoveredSave(
                        titleId = titleId,
                        gameName = gameName,
                        badge = badge,
                        fileName = name,
                        sizeBytes = f.length(),
                        documentUri = f.uri,
                        relativeDir = rel
                    )
                )
            }
        }

        // Also check extdata (used by some Pokémon spinoffs like Shuffle / Rumble / Mystery Dungeon)
        val extRel = SaveManager.relativeExtDataDir(titleId)
        val extDir = navigateDoc(rootDoc, extRel.split("/"))
        extDir?.listFiles()?.forEach { f ->
            val name = f.name ?: return@forEach
            if (f.isFile && f.length() > 0L && !name.endsWith(".bak", ignoreCase = true)) {
                out.add(
                    DiscoveredSave(
                        titleId = titleId,
                        gameName = "$gameName (ExtData)",
                        badge = "EXT",
                        fileName = name,
                        sizeBytes = f.length(),
                        documentUri = f.uri,
                        relativeDir = extRel
                    )
                )
            }
        }
    }

    private fun navigateDoc(root: DocumentFile, segments: List<String>, create: Boolean = false): DocumentFile? {
        var cur: DocumentFile? = root
        for (seg in segments) {
            if (seg.isBlank()) continue
            val next = cur?.listFiles()?.firstOrNull { it.name.equals(seg, ignoreCase = true) }
            cur = when {
                next != null -> next
                create -> cur?.createDirectory(seg)
                else -> null
            }
            if (cur == null) return null
        }
        return cur
    }

    fun readBytes(context: Context, save: DiscoveredSave): ByteArray {
        save.file?.let { if (it.canRead()) return it.readBytes() }
        val uri = save.documentUri ?: error("No readable file or URI for save")
        return context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: error("Could not open save file for reading")
    }

    fun readUriBytes(context: Context, uri: Uri): ByteArray =
        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: error("Could not read URI: $uri")

    fun writeUriBytes(context: Context, uri: Uri, bytes: ByteArray) {
        val stream = try {
            context.contentResolver.openOutputStream(uri, "rwt")
        } catch (_: Exception) {
            null
        } ?: context.contentResolver.openOutputStream(uri, "wt")
            ?: error("Could not open save URI for writing: $uri")

        stream.use { out ->
            out.write(bytes)
            out.flush()
        }

        // Verify byte length readback so silent SAF truncation/failure is caught immediately
        val check = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        if (check != null && check.size != bytes.size) {
            error("Save write verification failed (wrote ${bytes.size} bytes, read back ${check.size} bytes)")
        }
    }

    /**
     * Automatically saves a timestamped backup inside app external files
     * (never pollutes the game's data/00000001/ directory!)
     */
    fun createBackup(context: Context, titleId: Long, fileName: String, originalBytes: ByteArray): String? {
        val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val titleHex = String.format("%016X", titleId)
        val backupName = "${fileName}_${ts}.bak"
        return try {
            val backupDir = getLocalBackupDir(context, titleHex)
            File(backupDir, backupName).writeBytes(originalBytes)
            backupName
        } catch (_: Exception) {
            null
        }
    }

    fun listBackups(context: Context, titleId: Long): List<BackupRecord> {
        val titleHex = String.format("%016X", titleId)
        val dir = getLocalBackupDir(context, titleHex)
        return dir.listFiles()
            ?.filter { it.isFile }
            ?.sortedByDescending { it.lastModified() }
            ?.map { BackupRecord(it.name, it.length(), it.lastModified(), file = it) }
            ?: emptyList()
    }

    fun getLocalBackupDir(context: Context, titleHex: String): File {
        val base = File(context.getExternalFilesDir(null) ?: context.filesDir, "$BACKUP_DIR_NAME/$titleHex")
        base.mkdirs()
        return base
    }

    fun writeSaveWithBackup(context: Context, save: DiscoveredSave, newBytes: ByteArray): String? {
        val backupName = try {
            val orig = readBytes(context, save)
            createBackup(context, save.titleId, save.fileName, orig)
        } catch (_: Exception) {
            null
        }
        save.file?.let { f ->
            if (f.canWrite()) {
                f.writeBytes(newBytes)
                val checkLen = f.length()
                if (checkLen != newBytes.size.toLong()) {
                    error("Save file length mismatch after write ($checkLen vs ${newBytes.size})")
                }
                return backupName
            }
        }
        val uri = save.documentUri ?: error("Save file is not writable and has no SAF URI")
        writeUriBytes(context, uri, newBytes)
        return backupName
    }
}
