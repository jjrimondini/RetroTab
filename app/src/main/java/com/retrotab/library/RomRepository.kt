package com.retrotab.library

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.retrotab.R
import com.retrotab.game.SaveManager
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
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
    /** .sav files without any saved game inside: they are not imported. */
    val blankSaves: Int = 0,
    /** Files restored from a RetroTab backup. */
    val restored: Int = 0,
) {
    operator fun plus(o: ImportResult) = ImportResult(
        imported + o.imported, skipped + o.skipped, cia + o.cia, saves + o.saves, unmatchedSaves + o.unmatchedSaves,
        blankSaves + o.blankSaves, restored + o.restored,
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

    /**
     * Imports a RetroTab backup, a zip with .sav files from another emulator, or a single .sav file.
     * The .sav files are matched to the ROMs by name.
     */
    fun importSaves(uri: Uri): ImportResult {
        val saves = mutableMapOf<String, ByteArray>()
        var result = ImportResult(0, 0)
        openPeekable(uri).use { input ->
            if (startsWithZip(input)) {
                val restored = SaveManager.importBackup(context, input) { entryName, entry ->
                    if (isSave(entryName) && !collectSave(entryName, entry, saves)) result += ImportResult(0, 1)
                }
                result += ImportResult(0, 0, restored = restored)
            } else {
                val name = displayName(uri) ?: uri.lastPathSegment.orEmpty()
                require(isSave(name)) { context.getString(R.string.err_unsupported_save) }
                require(collectSave(name, input, saves)) { context.getString(R.string.err_save_too_large) }
            }
        }
        return result + attachSaves(saves)
    }

    /**
     * Reads the save picked for [rom], extracting it if the file is a zip. When the zip holds several saves,
     * the one named like the ROM is used.
     */
    fun readSaveFor(rom: RomEntry, uri: Uri): ByteArray = openPeekable(uri).use { input ->
        if (!startsWithZip(input)) {
            return readSave(input) ?: error(context.getString(R.string.err_save_too_large))
        }
        val saves = mutableMapOf<String, ByteArray>()
        var tooLarge = false
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory || !isSave(entry.name)) continue
                if (!collectSave(entry.name, zip, saves)) tooLarge = true
            }
        }
        if (saves.isEmpty()) {
            error(context.getString(if (tooLarge) R.string.err_save_too_large else R.string.err_no_save_in_zip))
        }
        saves.entries.firstOrNull { it.key.equals(rom.id, ignoreCase = true) }?.value
            ?: saves.values.singleOrNull()
            ?: error(context.getString(R.string.err_many_saves_in_zip))
    }

    private fun openPeekable(uri: Uri): BufferedInputStream =
        context.contentResolver.openInputStream(uri)?.buffered() ?: error(context.getString(R.string.err_read_file))

    private fun startsWithZip(input: BufferedInputStream): Boolean {
        input.mark(4)
        val head = ByteArray(4)
        var read = 0
        while (read < head.size) {
            val n = input.read(head, read, head.size - read)
            if (n < 0) break
            read += n
        }
        input.reset()
        return SaveManager.isZip(head)
    }

    /** Null if the file is too large to be a save. */
    private fun readSave(input: InputStream): ByteArray? =
        input.readNBytesCompat(SaveManager.MAX_SAVE_SIZE + 1).takeIf { it.size <= SaveManager.MAX_SAVE_SIZE }

    /** InputStream.readNBytes(int) exists only from API 33. */
    private fun InputStream.readNBytesCompat(max: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (out.size() < max) {
            val n = read(buffer, 0, minOf(buffer.size, max - out.size()))
            if (n < 0) break
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    /** Adds a save to [saves], keyed by its name without folder and extension. False if it is too large. */
    private fun collectSave(name: String, input: InputStream, saves: MutableMap<String, ByteArray>): Boolean {
        val data = readSave(input) ?: return false
        saves[sanitize(name.substringAfterLast('/')).substringBeforeLast('.')] = data
        return true
    }

    private fun isSave(name: String) = name.substringAfterLast('.', "").lowercase() in SaveManager.SAVE_EXTENSIONS

    /**
     * Matches the .sav files collected during the import to the ROMs with the same name (without extension,
     * case-insensitive), both the ones just imported and the ones already in the library.
     */
    private fun attachSaves(saves: Map<String, ByteArray>): ImportResult {
        if (saves.isEmpty()) return ImportResult(0, 0)
        val roms = Console.entries.filter { it.batterySave }.flatMap { list(it) }
        var matched = 0
        var unmatched = 0
        var blank = 0
        for ((base, data) in saves) {
            if (SaveManager.isBlank(data)) {
                blank++
                continue
            }
            val rom = roms.firstOrNull { it.id.equals(base, ignoreCase = true) }
            if (rom == null) {
                unmatched++
            } else {
                SaveManager(context, rom).importExternalSave(data)
                matched++
            }
        }
        return ImportResult(0, 0, saves = matched, unmatchedSaves = unmatched, blankSaves = blank)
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
                            if (!collectSave(entryName, zip, saves)) skipped++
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
            val collected = open()?.use { collectSave(name, it, saves) } ?: false
            return ImportResult(0, if (collected) 0 else 1)
        }
        val console = Console.fromFileName(name) ?: return ImportResult(0, 1)
        open()?.use { writeRom(console, name, it) } ?: return ImportResult(0, 1)
        return ImportResult(1, 0)
    }

    private fun writeRom(console: Console, name: String, input: InputStream) {
        val safeName = sanitize(name)
        val target = File(consoleDir(console), safeName)
        val tmp = File(target.parentFile, "$safeName.part")
        // PSP images can exceed 1 GB: if the storage fills up, do not leave the partial copy behind.
        try {
            tmp.outputStream().use { input.copyTo(it) }
        } catch (e: IOException) {
            tmp.delete()
            throw e
        }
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
