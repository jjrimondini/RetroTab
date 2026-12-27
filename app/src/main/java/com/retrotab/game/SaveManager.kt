package com.retrotab.game

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.retrotab.R
import com.retrotab.library.Console
import com.retrotab.library.RomEntry
import java.io.File
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Saves of a single game:
 *  - SRAM (the game's own save): filesDir/saves/<CONSOLE>/<id>.srm
 *  - states: filesDir/states/<CONSOLE>/<id>/slot<N>.state (+ slot<N>.png)
 * Slot 0 is the automatic one, written when the player leaves the game.
 */
class SaveManager(private val context: Context, rom: RomEntry) {

    private val sramFile = File(context.filesDir, "saves/${rom.console.name}/${rom.id}.srm")
    private val statesDir = File(context.filesDir, "states/${rom.console.name}/${rom.id}")

    data class SlotInfo(val slot: Int, val exists: Boolean, val timestamp: Long, val screenshot: File)

    fun readSram(): ByteArray? = sramFile.takeIf { it.exists() && it.length() > 0 }?.readBytes()

    fun writeSram(data: ByteArray) {
        if (data.isEmpty()) return
        writeAtomic(sramFile, data)
    }

    fun stateFile(slot: Int) = File(statesDir, "slot$slot.state")
    private fun screenshotFile(slot: Int) = File(statesDir, "slot$slot.png")

    fun readState(slot: Int): ByteArray? = stateFile(slot).takeIf { it.exists() }?.readBytes()

    fun writeState(slot: Int, data: ByteArray, screenshot: Bitmap?) {
        writeAtomic(stateFile(slot), data)
        if (screenshot != null) {
            val png = java.io.ByteArrayOutputStream()
            screenshot.compress(Bitmap.CompressFormat.PNG, 90, png)
            writeAtomic(screenshotFile(slot), png.toByteArray())
        }
    }

    fun slotInfo(slot: Int): SlotInfo {
        val f = stateFile(slot)
        return SlotInfo(slot, f.exists(), if (f.exists()) f.lastModified() else 0L, screenshotFile(slot))
    }

    fun hasAutoState() = stateFile(AUTO_SLOT).exists()

    /** Screenshot of the most recent state, used as the cover in the library. */
    fun latestScreenshot(): Bitmap? =
        (0..MANUAL_SLOTS)
            .map { screenshotFile(it) }
            .filter { it.exists() }
            .maxByOrNull { it.lastModified() }
            ?.let { BitmapFactory.decodeFile(it.absolutePath) }

    private val console = rom.console
    private val sramBackup = File(sramFile.parentFile, "${rom.id}.srm.bak")
    private val importedOriginal = File(sramFile.parentFile, "${rom.id}.imported.sav")

    fun hasSram() = sramFile.exists() && sramFile.length() > 0

    /**
     * Imports the battery save (.sav/.srm) created by another emulator, for example John GBA.
     * Keeps a copy of the current save (.srm.bak) and of the original imported file, and deletes the
     * automatic state: otherwise "Resume" would load the old SRAM stored inside that state.
     * Files that hold no save at all are rejected before anything is written.
     * Returns the size in bytes that was actually imported.
     */
    fun importExternalSave(data: ByteArray): Int {
        require(!isZip(data)) { context.getString(R.string.err_unsupported_save) }
        require(!isBlank(data)) { context.getString(R.string.err_blank_save) }
        val normalized = normalizeSize(data)
        writeAtomic(importedOriginal, data)
        if (sramFile.exists()) sramFile.copyTo(sramBackup, overwrite = true)
        writeAtomic(sramFile, normalized)
        stateFile(AUTO_SLOT).delete()
        File(statesDir, "slot$AUTO_SLOT.png").delete()
        return normalized.size
    }

    /** The current save as a raw .sav file, which other emulators can import. */
    fun exportSram(): ByteArray? = readSram()

    /**
     * GBA cartridges use fixed sizes (EEPROM 512 B/8 KB, SRAM 32 KB, Flash 64/128 KB).
     * Some emulators append extra data (e.g. RTC): it is cut off, otherwise the core rejects the file.
     */
    private fun normalizeSize(data: ByteArray): ByteArray {
        if (console != Console.GBA) return data
        val size = GBA_SAVE_SIZES.lastOrNull { it <= data.size } ?: return data
        return if (size == data.size) data else data.copyOf(size)
    }

    fun deleteAll() {
        sramFile.delete()
        sramBackup.delete()
        importedOriginal.delete()
        statesDir.deleteRecursively()
    }

    companion object {
        const val AUTO_SLOT = 0
        const val MANUAL_SLOTS = 4
        private val GBA_SAVE_SIZES = listOf(512, 8 * 1024, 32 * 1024, 64 * 1024, 128 * 1024)

        /** Extensions recognized as battery saves from other emulators. */
        val SAVE_EXTENSIONS = setOf("sav", "srm", "sa1")

        /** Battery saves are much smaller than this: a larger file is something else. */
        const val MAX_SAVE_SIZE = 1024 * 1024

        /** Memory that was never written: other emulators create such a file before the first in-game save. */
        fun isBlank(data: ByteArray) = data.all { it == 0xFF.toByte() } || data.all { it == 0.toByte() }

        /** Recognizes a zip from its content, because the file name is not always reliable. */
        fun isZip(data: ByteArray) =
            data.size >= 4 && data[0] == 'P'.code.toByte() && data[1] == 'K'.code.toByte() &&
                data[2] == 3.toByte() && data[3] == 4.toByte()

        /** Writes to a temporary file and then renames it, so a crash never leaves a half-written file. */
        fun writeAtomic(target: File, data: ByteArray) {
            target.parentFile?.mkdirs()
            val tmp = File(target.parentFile, target.name + ".tmp")
            tmp.outputStream().use { out ->
                out.write(data)
                out.fd.sync()
            }
            if (!tmp.renameTo(target)) {
                target.delete()
                check(tmp.renameTo(target)) { "Could not write ${target.name}" }
            }
        }

        // core-saves/ and system/ hold the saves that some cores (e.g. Citra for the 3DS) write on their own.
        // controls/ holds the touch control configurations.
        private val BACKUP_ROOTS = listOf("saves", "states", "core-saves", "system", "controls")

        /** Exports saves/, states/ and the core folders to a zip file picked by the user. Returns the number of files. */
        fun exportBackup(context: Context, uri: Uri): Int {
            var count = 0
            val out = context.contentResolver.openOutputStream(uri, "wt") ?: error("Could not open the file")
            ZipOutputStream(out.buffered()).use { zip ->
                for (root in BACKUP_ROOTS) {
                    val dir = File(context.filesDir, root)
                    dir.walkTopDown()
                        // Extracted from the APK, so there is no need to export them.
                        .onEnter { it.parentFile?.name != "system" || !it.name.startsWith(PspAssets.DIR) }
                        .filter { it.isFile && !it.name.endsWith(".tmp") }.forEach { f ->
                        zip.putNextEntry(ZipEntry(f.relativeTo(context.filesDir).invariantSeparatorsPath))
                        f.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                        count++
                    }
                }
            }
            return count
        }

        /** saves/ and states/ always contain one folder per console: "saves/game.sav" is not from our backup. */
        private fun isBackupEntry(name: String): Boolean {
            val parts = name.split('/')
            return when (parts[0]) {
                "saves", "states" -> parts.size > 2 && Console.entries.any { it.name == parts[1] }
                in BACKUP_ROOTS -> parts.size > 1
                else -> false
            }
        }

        /**
         * Imports a backup created with [exportBackup]. Files with the same name are overwritten.
         * Entries that do not belong to a backup are passed to [onOtherEntry]. Returns the number of restored files.
         */
        fun importBackup(context: Context, input: InputStream, onOtherEntry: (String, InputStream) -> Unit): Int {
            var count = 0
            val base = context.filesDir.canonicalFile
            ZipInputStream(input).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.isDirectory) continue
                    if (!isBackupEntry(entry.name)) {
                        onOtherEntry(entry.name, zip)
                        continue
                    }
                    val target = File(base, entry.name).canonicalFile
                    // Guard against "../" paths in the zip.
                    if (!target.path.startsWith(base.path + File.separator)) continue
                    writeAtomic(target, zip.readBytes())
                    count++
                }
            }
            return count
        }
    }
}
