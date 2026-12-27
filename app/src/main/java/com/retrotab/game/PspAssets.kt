package com.retrotab.game

import android.content.Context
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

/** Support files of the PPSSPP core (fonts, shaders, compatibility list), extracted from the APK to system/PPSSPP. */
object PspAssets {
    const val DIR = "PPSSPP"
    private const val ASSET = "PPSSPP.zip"
    private const val MARKER = ".retrotab"

    /** Extracts the files the first time and after every update of the app. */
    @Synchronized
    fun ensure(context: Context) {
        val version = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime.toString()
        install(File(context.filesDir, "system"), version) { context.assets.open(ASSET) }
    }

    /** The marker is written last, in the temporary folder: an interrupted extraction is repeated from scratch. */
    fun install(systemDir: File, version: String, open: () -> InputStream) {
        val target = File(systemDir, DIR)
        val marker = File(target, MARKER)
        if (marker.exists() && marker.readText() == version) return

        val tmp = File(systemDir, "$DIR.tmp")
        tmp.deleteRecursively()
        check(tmp.mkdirs()) { "Could not create ${tmp.name}" }
        val base = tmp.canonicalFile
        ZipInputStream(open().buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory) continue
                val file = File(base, entry.name.removePrefix("$DIR/")).canonicalFile
                check(file.path.startsWith(base.path + File.separator)) { "Invalid path in $ASSET" }
                file.parentFile?.mkdirs()
                file.outputStream().use { zip.copyTo(it) }
            }
        }
        File(tmp, MARKER).writeText(version)
        target.deleteRecursively()
        check(tmp.renameTo(target)) { "Could not install $DIR" }
    }
}
