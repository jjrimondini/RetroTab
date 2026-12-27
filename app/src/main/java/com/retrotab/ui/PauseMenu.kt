package com.retrotab.ui

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.retrotab.R
import com.retrotab.game.ControlsStore
import com.retrotab.game.SaveManager
import java.text.DateFormat
import java.util.Date

private enum class MenuPage { MAIN, SAVE, LOAD, CONTROLS }

/** A touch control configuration as shown in the menu. Slot 0 is the built-in one; [name] is null if not renamed. */
data class ControlSlot(val slot: Int, val name: String?, val exists: Boolean, val active: Boolean)

@Composable
fun controlSlotName(slot: Int, name: String?): String = when {
    slot == ControlsStore.DEFAULT_SLOT -> stringResource(R.string.controls_default)
    else -> name ?: stringResource(R.string.controls_slot, slot)
}

@Composable
fun PauseMenu(
    open: Boolean,
    /** Hides the menu without closing it, so it comes back on the same page. */
    hidden: Boolean,
    title: String,
    slots: List<SaveManager.SlotInfo>,
    slotVersion: Int,
    onResume: () -> Unit,
    onSave: (Int) -> Unit,
    onLoad: (Int) -> Unit,
    onReset: () -> Unit,
    onExit: () -> Unit,
    controls: List<ControlSlot>,
    onUseControls: (Int) -> Unit,
    onEditControls: (Int) -> Unit,
    onRenameControls: (Int, String) -> Unit,
) {
    var page by remember { mutableStateOf(MenuPage.MAIN) }
    LaunchedEffect(open) { if (open) page = MenuPage.MAIN }

    AnimatedVisibility(visible = open && !hidden, enter = fadeIn(), exit = fadeOut()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.75f))
                // Swallows touches so they do not reach the pad underneath.
                .clickable(remember { MutableInteractionSource() }, indication = null) {},
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.width(if (page == MenuPage.MAIN) 360.dp else 720.dp),
            ) {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    when (page) {
                        MenuPage.MAIN -> {
                            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                            Text(stringResource(R.string.paused), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(4.dp))
                            MenuButton(Icons.Default.PlayArrow, stringResource(R.string.resume), onResume)
                            MenuButton(Icons.Default.Save, stringResource(R.string.save_state)) { page = MenuPage.SAVE }
                            MenuButton(Icons.Default.FileDownload, stringResource(R.string.load_state)) { page = MenuPage.LOAD }
                            MenuButton(Icons.Default.SportsEsports, stringResource(R.string.controls)) { page = MenuPage.CONTROLS }
                            MenuButton(Icons.Default.RestartAlt, stringResource(R.string.reset_game), onReset)
                            MenuButton(Icons.AutoMirrored.Filled.ExitToApp, stringResource(R.string.save_and_exit), onExit)
                        }
                        MenuPage.SAVE, MenuPage.LOAD -> {
                            val saving = page == MenuPage.SAVE
                            BackButton(stringResource(if (saving) R.string.save_to_slot else R.string.load_from_slot)) { page = MenuPage.MAIN }
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                slots.forEach { info ->
                                    SlotCard(
                                        info = info,
                                        version = slotVersion,
                                        enabled = saving || info.exists,
                                        modifier = Modifier.weight(1f),
                                    ) { if (saving) onSave(info.slot) else onLoad(info.slot) }
                                }
                            }
                        }
                        MenuPage.CONTROLS -> {
                            BackButton(stringResource(R.string.controls)) { page = MenuPage.MAIN }
                            controls.forEach { ControlSlotRow(it, onUseControls, onEditControls, onRenameControls) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BackButton(text: String, onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, null)
        Spacer(Modifier.width(8.dp))
        Text(text)
    }
}

/** Tap a configuration to use it. The built-in one cannot be edited, an empty slot can only be edited. */
@Composable
private fun ControlSlotRow(info: ControlSlot, onUse: (Int) -> Unit, onEdit: (Int) -> Unit, onRename: (Int, String) -> Unit) {
    var renaming by remember { mutableStateOf(false) }
    val name = controlSlotName(info.slot, info.name)
    val custom = info.slot != ControlsStore.DEFAULT_SLOT
    Row(
        Modifier.fillMaxWidth().clickable(enabled = info.exists) { onUse(info.slot) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = info.active, enabled = info.exists, onClick = { onUse(info.slot) })
        Text(name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (!info.exists) Text(stringResource(R.string.slot_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (custom && info.exists) TextButton(onClick = { renaming = true }) { Text(stringResource(R.string.rename)) }
        if (custom) TextButton(onClick = { onEdit(info.slot) }) { Text(stringResource(R.string.edit)) }
    }

    if (renaming) {
        var text by remember { mutableStateOf(name) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text(stringResource(R.string.rename)) },
            text = {
                OutlinedTextField(text, onValueChange = { text = it.take(ControlsStore.MAX_NAME) }, singleLine = true)
            },
            confirmButton = {
                TextButton(onClick = {
                    renaming = false
                    if (text != name) onRename(info.slot, text)
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun MenuButton(icon: ImageVector, text: String, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, modifier = Modifier.fillMaxWidth().height(52.dp)) {
        Icon(icon, null)
        Spacer(Modifier.width(12.dp))
        Text(text, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun SlotCard(
    info: SaveManager.SlotInfo,
    version: Int,
    enabled: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val bitmap = remember(info.screenshot.path, info.timestamp, version) {
        if (info.exists && info.screenshot.exists()) BitmapFactory.decodeFile(info.screenshot.path) else null
    }
    Card(
        modifier = modifier.clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(14.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(4f / 3f)
                .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                .background(Color(0xFF0B0B10)),
            contentAlignment = Alignment.Center,
        ) {
            if (bitmap != null) {
                Image(bitmap.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Text(stringResource(R.string.slot_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Column(Modifier.padding(10.dp)) {
            Text(stringResource(R.string.slot_number, info.slot), fontWeight = FontWeight.SemiBold)
            Text(
                if (info.exists) DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(info.timestamp)) else "—",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
