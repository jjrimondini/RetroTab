package com.retrotab.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.retrotab.R
import com.retrotab.game.GameActivity
import com.retrotab.game.PspAssets
import com.retrotab.game.SaveManager
import com.retrotab.library.Console
import com.retrotab.library.ImportResult
import com.retrotab.library.RomEntry
import com.retrotab.library.RomRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen() {
    val context = LocalContext.current
    val repo = remember { RomRepository(context.applicationContext) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    var tab by remember { mutableIntStateOf(0) }
    var refresh by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    var resumeFor by remember { mutableStateOf<RomEntry?>(null) }
    var deleteFor by remember { mutableStateOf<RomEntry?>(null) }
    var optionsFor by remember { mutableStateOf<RomEntry?>(null) }
    // Game the .sav import/export file picker refers to.
    var saveTarget by remember { mutableStateOf<RomEntry?>(null) }
    var pendingSaveImport by remember { mutableStateOf<Pair<RomEntry, Uri>?>(null) }

    val console = Console.entries[tab]
    LifecycleResumeEffect(Unit) { refresh++; onPauseOrDispose {} }

    val roms by produceState(emptyList<RomEntry>(), console, refresh) {
        value = withContext(Dispatchers.IO) { repo.list(console) }
    }

    fun runImport(block: () -> ImportResult) {
        scope.launch {
            busy = true
            val r = runCatching { withContext(Dispatchers.IO) { block() } }
            busy = false
            refresh++
            snackbar.showSnackbar(
                r.fold(
                    onSuccess = { res ->
                        val r = context.resources
                        fun part(id: Int, n: Int) = r.getQuantityString(id, n, n)
                        buildString {
                            append(part(R.plurals.import_roms, res.imported))
                            if (res.saves > 0) append(part(R.plurals.import_saves, res.saves))
                            if (res.skipped > 0) append(part(R.plurals.import_skipped, res.skipped))
                            if (res.unmatchedSaves > 0) append(part(R.plurals.import_unmatched_saves, res.unmatchedSaves))
                            if (res.blankSaves > 0) append(part(R.plurals.import_blank_saves, res.blankSaves))
                            if (res.cia > 0) append(part(R.plurals.import_cia, res.cia))
                        }
                    },
                    onFailure = { context.getString(R.string.import_failed, it.message.orEmpty()) },
                )
            )
        }
    }

    fun runBackup(successRes: Int, failureRes: Int, block: () -> Int) {
        scope.launch {
            busy = true
            val r = runCatching { withContext(Dispatchers.IO) { block() } }
            busy = false
            refresh++
            snackbar.showSnackbar(
                r.fold({ context.getString(successRes, it) }, { context.getString(failureRes, it.message.orEmpty()) })
            )
        }
    }

    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        if (uris.isNotEmpty()) runImport { repo.importUris(uris) }
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) runImport { repo.importTree(uri) }
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri: Uri? ->
        if (uri != null) runBackup(R.string.backup_exported, R.string.backup_export_failed) { SaveManager.exportBackup(context, uri) }
    }
    fun runSaveAction(block: () -> String) {
        scope.launch {
            busy = true
            val r = runCatching { withContext(Dispatchers.IO) { block() } }
            busy = false
            refresh++
            snackbar.showSnackbar(
                r.getOrElse { context.getString(R.string.operation_failed, it.message.orEmpty()) },
                duration = SnackbarDuration.Long,
            )
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) runSaveAction { savesImportMessage(context, repo.importSaves(uri)) }
    }

    val importSaveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val rom = saveTarget
        if (uri != null && rom != null) {
            if (SaveManager(context, rom).hasSram()) {
                pendingSaveImport = rom to uri // ask for confirmation before replacing
            } else {
                runSaveAction { importSave(context, repo, rom, uri) }
            }
        }
    }
    val exportSaveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri: Uri? ->
        val rom = saveTarget
        if (uri != null && rom != null) runSaveAction { exportSave(context, rom, uri) }
    }

    fun launch(rom: RomEntry, resume: Boolean) {
        if (busy) return
        scope.launch {
            if (rom.console == Console.PSP) {
                busy = true
                val ready = runCatching { withContext(Dispatchers.IO) { PspAssets.ensure(context) } }
                busy = false
                ready.onFailure {
                    snackbar.showSnackbar(context.getString(R.string.operation_failed, it.message.orEmpty()))
                    return@launch
                }
            }
            context.startActivity(GameActivity.intent(context, rom, resume))
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.SportsEsports, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Text("RetroTab", fontWeight = FontWeight.Bold)
                        }
                    },
                    actions = {
                        if (busy) CircularProgressIndicator(Modifier.size(24.dp).padding(end = 4.dp), strokeWidth = 2.dp)
                        TextButton(onClick = { pickFiles.launch(arrayOf("*/*")) }) {
                            Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.add_roms))
                        }
                        TextButton(onClick = { pickFolder.launch(null) }) {
                            Icon(Icons.Default.CreateNewFolder, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.from_folder))
                        }
                        Box {
                            IconButton(onClick = { menuExpanded = true }) { Icon(Icons.Default.MoreVert, stringResource(R.string.more)) }
                            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.export_saves_zip)) },
                                    onClick = { menuExpanded = false; exportLauncher.launch(context.getString(R.string.backup_file_name)) },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.import_saves_zip)) },
                                    onClick = { menuExpanded = false; importLauncher.launch(arrayOf("*/*")) },
                                )
                            }
                        }
                    },
                )
                PrimaryTabRow(selectedTabIndex = tab) {
                    Console.entries.forEachIndexed { i, c ->
                        Tab(selected = tab == i, onClick = { tab = i }, text = { Text(c.label) })
                    }
                }
            }
        },
    ) { padding ->
        if (roms.isEmpty()) {
            EmptyLibrary(console, Modifier.padding(padding))
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(200.dp),
                contentPadding = PaddingValues(20.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.padding(padding).fillMaxSize(),
            ) {
                items(roms, key = { it.file.path }) { rom ->
                    RomCard(
                        rom = rom,
                        refresh = refresh,
                        onClick = {
                            if (SaveManager(context, rom).hasAutoState()) resumeFor = rom else launch(rom, resume = false)
                        },
                        onLongClick = { optionsFor = rom },
                    )
                }
            }
        }
    }

    resumeFor?.let { rom ->
        AlertDialog(
            onDismissRequest = { resumeFor = null },
            title = { Text(rom.title) },
            text = { Text(stringResource(R.string.resume_question)) },
            confirmButton = { TextButton(onClick = { resumeFor = null; launch(rom, resume = true) }) { Text(stringResource(R.string.resume)) } },
            dismissButton = { TextButton(onClick = { resumeFor = null; launch(rom, resume = false) }) { Text(stringResource(R.string.start_over)) } },
        )
    }

    optionsFor?.let { rom ->
        val hasSave = remember(rom, refresh) { SaveManager(context, rom).hasSram() }
        AlertDialog(
            onDismissRequest = { optionsFor = null },
            title = { Text(rom.title) },
            text = {
                Column {
                    if (rom.console.batterySave) TextButton(onClick = {
                        optionsFor = null; saveTarget = rom
                        importSaveLauncher.launch(arrayOf("*/*"))
                    }) { Text(stringResource(R.string.import_save_from_emulator)) }
                    if (rom.console.batterySave) TextButton(enabled = hasSave, onClick = {
                        optionsFor = null; saveTarget = rom
                        exportSaveLauncher.launch("${rom.id}.sav")
                    }) { Text(stringResource(R.string.export_save)) }
                    TextButton(onClick = { optionsFor = null; deleteFor = rom }) {
                        Text(stringResource(R.string.delete_game), color = MaterialTheme.colorScheme.secondary)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { optionsFor = null }) { Text(stringResource(R.string.close)) } },
        )
    }

    pendingSaveImport?.let { (rom, uri) ->
        AlertDialog(
            onDismissRequest = { pendingSaveImport = null },
            title = { Text(stringResource(R.string.replace_save_title)) },
            text = {
                Text(stringResource(R.string.replace_save_text, rom.title))
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingSaveImport = null
                    runSaveAction { importSave(context, repo, rom, uri) }
                }) { Text(stringResource(R.string.replace)) }
            },
            dismissButton = { TextButton(onClick = { pendingSaveImport = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    deleteFor?.let { rom ->
        var alsoSaves by remember(rom) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { deleteFor = null },
            title = { Text(stringResource(R.string.delete_title, rom.title)) },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = alsoSaves, onCheckedChange = { alsoSaves = it })
                    Text(stringResource(if (rom.console.batterySave) R.string.delete_also_saves else R.string.delete_also_states))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    repo.delete(rom, alsoSaves)
                    deleteFor = null
                    refresh++
                }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.secondary) }
            },
            dismissButton = { TextButton(onClick = { deleteFor = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** Says what was really imported from the ⋮ menu; fails if there was nothing to import. */
private fun savesImportMessage(context: android.content.Context, res: ImportResult): String {
    fun part(id: Int, n: Int) = context.resources.getQuantityString(id, n, n)
    val message = buildString {
        if (res.restored > 0) append(" · ").append(context.getString(R.string.backup_imported, res.restored))
        if (res.saves > 0) append(" · ").append(part(R.plurals.saves_imported, res.saves))
        if (res.unmatchedSaves > 0) append(part(R.plurals.import_unmatched_saves, res.unmatchedSaves))
        if (res.blankSaves > 0) append(part(R.plurals.import_blank_saves, res.blankSaves))
        if (res.skipped > 0) append(" · ").append(context.getString(R.string.err_save_too_large))
    }
    check(message.isNotEmpty()) { context.getString(R.string.err_no_save_in_zip) }
    return message.removePrefix(" · ")
}

private fun importSave(context: android.content.Context, repo: RomRepository, rom: RomEntry, uri: Uri): String {
    val size = SaveManager(context, rom).importExternalSave(repo.readSaveFor(rom, uri))
    return context.getString(R.string.save_imported, size / 1024)
}

private fun exportSave(context: android.content.Context, rom: RomEntry, uri: Uri): String {
    val data = SaveManager(context, rom).exportSram() ?: error(context.getString(R.string.err_no_save_yet))
    context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(data) }
        ?: error(context.getString(R.string.err_write_file))
    return context.getString(R.string.save_exported, data.size / 1024)
}

@Composable
private fun EmptyLibrary(console: Console, modifier: Modifier) {
    Column(
        modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Default.SportsEsports, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.empty_library_title, console.label), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.empty_library_text, console.extensions.joinToString { ".$it" }),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        console.importHint?.let {
            Spacer(Modifier.height(8.dp))
            Text(stringResource(it), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RomCard(rom: RomEntry, refresh: Int, onClick: () -> Unit, onLongClick: () -> Unit) {
    val context = LocalContext.current
    val cover by produceState<Bitmap?>(null, rom.file.path, refresh) {
        value = withContext(Dispatchers.IO) { SaveManager(context, rom).latestScreenshot() }
    }
    Card(
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(4f / 3f)
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .background(consoleColor(rom.console)),
            contentAlignment = Alignment.Center,
        ) {
            val bmp = cover
            if (bmp != null) {
                Image(bmp.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Text(rom.console.label, style = MaterialTheme.typography.headlineMedium, color = Color.White.copy(alpha = 0.8f), fontWeight = FontWeight.Black)
            }
        }
        Text(
            rom.title,
            modifier = Modifier.padding(12.dp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            fontWeight = FontWeight.Medium,
        )
    }
}

private fun consoleColor(console: Console) = when (console) {
    Console.GBA -> Color(0xFF3D2C8D)
    Console.GBC -> Color(0xFF1F6F5C)
    Console.N64 -> Color(0xFF8D2C3D)
    Console.NDS -> Color(0xFF5C6370)
    Console.N3DS -> Color(0xFFB0303A)
    Console.PSP -> Color(0xFF2C5C8D)
}
