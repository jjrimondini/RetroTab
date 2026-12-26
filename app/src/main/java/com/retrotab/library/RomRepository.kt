package com.retrotab.library

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.retrotab.game.SaveManager
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

data class RomEntry(val console: Console, val file: File) {
    /** Stable game identifier, used to name saves and states. */
    val id: String get() = file.nameWithoutExtension
    val title: String get() = id.replace('_', ' ')
}

data class ImportResult(
    val imported: Int,
    val skipped: Int,
    val cia: Int = 0,
    /** .sav saves matched to a ROM with the same name. */
    val saves: Int = 0,
    /** .sav saves with no ROM of the same name. */
    val unmatchedSaves: Int = 0,
) {
    operator fun plus(o: ImportResult) = ImportResult(
        imported + o.imported, skipped + o.skipped, cia + o.cia, saves + o.saves, unmatchedSaves + o.unmatchedSaves,
    )
}

/** Manages the ROMs copied into the app's private storage (filesDir/roms/<CONSOLE>/). */
class RomRepository(private val context: Context) {

    private fun consoleDir(console: Console) =
        File(context.filesDir, "roms/${console.name}").apply { mkdirs() }

    fun list(console: Console): List<RomEntry> =
        consoleDir(console).listFiles()
            .orEmpty()
            .filter { it.isFile && Console.fromFileName(it.name) == console }
            .sortedBy { it.name.lowercase() }
            .map { RomEntry(console, it) }

    fun delete(rom: RomEntry, alsoSaves: Boolean) {
        rom.file.delete()
        if (alsoSaves) SaveManager(context, rom).deleteAll()
    }

    /** Imports single files (.zip included) picked with the document picker. */
    fun importUris(uris: List<Uri>): ImportResult {
        var total = ImportResult(0, 0)
        val saves = mutableMapOf<String, ByteArray>()
        for (uri in uris) {
            val name = displayName(uri) ?: uri.lastPathSegment ?: continue
            total += importStream(name, saves) { context.contentResolver.openInputStream(uri) }
        }
        return total + attachSaves(saves)
    }

    /** Recursively imports every ROM in a folder picked with OPEN_DOCUMENT_TREE. */
    fun importTree(treeUri: Uri): ImportResult {
        var total = ImportResult(0, 0)
        val saves = mutableMapOf<String, ByteArray>()
        val rootId = DocumentsContract.getTreeDocumentId(treeUri)
        val pending = ArrayDeque(listOf(rootId))
        while (pending.isNotEmpty()) {
            val docId = pending.removeFirst()
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            context.contentResolver.query(
                children,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                ),
                null, null, null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val childId = c.getString(0)
                    val name = c.getString(1) ?: continue
                    val mime = c.getString(2)
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        pending.add(childId)
                        continue
                    }
                    if (name.endsWith(".cia", true)) { total += ImportResult(0, 0, cia = 1); continue }
                    if (Console.fromFileName(name) == null && !name.endsWith(".zip", true) && !isSave(name)) continue
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                    total += importStream(name, saves) { context.contentResolver.openInputStream(docUri) }
                }
            }
        }
        return total + attachSaves(saves)
    }

    private fun isSave(name: String) = name.substringAfterLast('.', "").lowercase() in SaveManager.SAVE_EXTENSIONS

    /**
     * Matches the .sav files collected during the import to the ROMs with the same name (without extension,
     * case-insensitive), both the ones just imported and the ones already in the library.
     */
    private fun attachSaves(saves: Map<String, ByteArray>): ImportResult {
        if (saves.isEmpty()) return ImportResult(0, 0)
        val roms = Console.entries.flatMap { list(it) }
        var matched = 0
        var unmatched = 0
        for ((base, data) in saves) {
            val rom = roms.firstOrNull { it.id.equals(base, ignoreCase = true) }
            if (rom == null) {
                unmatched++
            } else {
                SaveManager(context, rom).importExternalSave(data)
                matched++
            }
        }
        return ImportResult(0, 0, saves = matched, unmatchedSaves = unmatched)
    }

    private fun importStream(name: String, saves: MutableMap<String, ByteArray>, open: () -> InputStream?): ImportResult {
        if (name.endsWith(".zip", ignoreCase = true)) {
            var imported = 0
            var skipped = 0
            open()?.use { raw ->
                ZipInputStream(raw.buffered()).use { zip ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        if (entry.isDirectory) continue
                        val entryName = entry.name.substringAfterLast('/')
                        val console = Console.fromFileName(entryName)
                        if (isSave(entryName)) {
                            saves[sanitize(entryName).substringBeforeLast('.')] = zip.readBytes()
                        } else if (console == null) {
                            skipped++
                        } else {
                            writeRom(console, entryName, zip)
                            imported++
                        }
                    }
                }
            }
            return ImportResult(imported, skipped)
        }
        if (name.endsWith(".cia", ignoreCase = true)) return ImportResult(0, 0, cia = 1)
        if (isSave(name)) {
            open()?.use { saves[sanitize(name).substringBeforeLast('.')] = it.readBytes() }
            return ImportResult(0, 0)
        }
        val console = Console.fromFileName(name) ?: return ImportResult(0, 1)
        open()?.use { writeRom(console, name, it) } ?: return ImportResult(0, 1)
        return ImportResult(1, 0)
    }

    private fun writeRom(console: Console, name: String, input: InputStream) {
        val safeName = sanitize(name)
        val target = File(consoleDir(console), safeName)
        val tmp = File(target.parentFile, "$safeName.part")
        tmp.outputStream().use { input.copyTo(it) }
        if (!tmp.renameTo(target)) {
            target.delete()
            tmp.renameTo(target)
        }
    }

    private fun sanitize(name: String) = name.replace(Regex("[\\\\/:*?\"<>|]"), "_")

    private fun displayName(uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
}
