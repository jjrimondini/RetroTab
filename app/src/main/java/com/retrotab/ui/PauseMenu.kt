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
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import com.retrotab.R
import com.retrotab.game.SaveManager
import java.text.DateFormat
import java.util.Date

private enum class MenuPage { MAIN, SAVE, LOAD }

@Composable
fun PauseMenu(
    open: Boolean,
    title: String,
    slots: List<SaveManager.SlotInfo>,
    slotVersion: Int,
    onResume: () -> Unit,
    onSave: (Int) -> Unit,
    onLoad: (Int) -> Unit,
    onReset: () -> Unit,
    onExit: () -> Unit,
) {
    var page by remember { mutableStateOf(MenuPage.MAIN) }
    LaunchedEffect(open) { if (open) page = MenuPage.MAIN }

    AnimatedVisibility(visible = open, enter = fadeIn(), exit = fadeOut()) {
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
                            MenuButton(Icons.Default.RestartAlt, stringResource(R.string.reset_game), onReset)
                            MenuButton(Icons.AutoMirrored.Filled.ExitToApp, stringResource(R.string.save_and_exit), onExit)
                        }
                        MenuPage.SAVE, MenuPage.LOAD -> {
                            val saving = page == MenuPage.SAVE
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { page = MenuPage.MAIN }) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(stringResource(if (saving) R.string.save_to_slot else R.string.load_from_slot))
                                }
                            }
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
                    }
                }
            }
        }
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
