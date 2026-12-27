package com.acecam.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.acecam.app.R
import com.acecam.app.storage.PrivateStorageManager
import com.acecam.app.storage.RecordingItem
import com.acecam.app.ui.i18n.LocalAceStrings
import com.acecam.app.ui.theme.AceColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LibraryScreen(
    recordings: List<RecordingItem>,
    isLoading: Boolean,
    exportingFileName: String?,
    hasEmergencyPhone: Boolean,
    onRefresh: () -> Unit,
    onPlay: (RecordingItem) -> Unit,
    onExportToGallery: (RecordingItem) -> Unit,
    onShare: (RecordingItem) -> Unit,
    onSendToEmergencyWhatsApp: (RecordingItem) -> Unit,
    onDelete: (RecordingItem) -> Unit,
    loadThumbnail: suspend (RecordingItem) -> Bitmap?
) {
    val s = LocalAceStrings.current
    var pendingDelete by remember { mutableStateOf<RecordingItem?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AceColors.Background)
            .padding(horizontal = 20.dp, vertical = 16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = s.recordingsTitle,
                    style = MaterialTheme.typography.headlineMedium,
                    color = AceColors.TextPrimary
                )
                val totalBytes = remember(recordings) { recordings.sumOf { it.sizeBytes } }
                Text(
                    text = if (recordings.isEmpty()) {
                        s.privateVaultSubtitle
                    } else {
                        s.clipsCountLabel(recordings.size, PrivateStorageManager.formatBytes(totalBytes))
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = AceColors.TextMuted
                )
            }

            IconButton(onClick = onRefresh) {
                Icon(
                    painter = painterResource(R.drawable.ic_refresh),
                    contentDescription = s.refreshDesc,
                    tint = AceColors.TextSecondary
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        when {
            isLoading && recordings.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        color = AceColors.TextSecondary,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            recordings.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            painter = painterResource(R.drawable.ic_videocam_off),
                            contentDescription = null,
                            tint = AceColors.TextMuted,
                            modifier = Modifier.size(40.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = s.noRecordingsTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = AceColors.TextPrimary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = s.noRecordingsSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = AceColors.TextMuted
                        )
                    }
                }
            }

            else -> {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 16.dp)
                ) {
                    items(recordings, key = { it.file.absolutePath }) { item ->
                        RecordingCard(
                            item = item,
                            isExporting = exportingFileName == item.name,
                            showEmergencyWhatsApp = hasEmergencyPhone,
                            onPlay = { onPlay(item) },
                            onExport = { onExportToGallery(item) },
                            onShare = { onShare(item) },
                            onEmergencyWhatsApp = { onSendToEmergencyWhatsApp(item) },
                            onDeleteClick = { pendingDelete = item },
                            loadThumbnail = loadThumbnail
                        )
                    }
                }
            }
        }
    }

    pendingDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = AceColors.Surface,
            titleContentColor = AceColors.TextPrimary,
            textContentColor = AceColors.TextSecondary,
            title = { Text(s.deleteDialogTitle) },
            text = { Text(s.deleteDialogBody(item.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDelete(item)
                        pendingDelete = null
                    }
                ) {
                    Text(s.deleteConfirm, color = AceColors.RecordRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(s.cancel, color = AceColors.TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun RecordingCard(
    item: RecordingItem,
    isExporting: Boolean,
    showEmergencyWhatsApp: Boolean,
    onPlay: () -> Unit,
    onExport: () -> Unit,
    onShare: () -> Unit,
    onEmergencyWhatsApp: () -> Unit,
    onDeleteClick: () -> Unit,
    loadThumbnail: suspend (RecordingItem) -> Bitmap?
) {
    val s = LocalAceStrings.current
    var thumbnail by remember(item.file.absolutePath) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(item.file.absolutePath) {
        thumbnail = loadThumbnail(item)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPlay),
        shape = RoundedCornerShape(16.dp),
        color = AceColors.Surface,
        border = BorderStroke(1.dp, AceColors.Border)
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Thumbnail with duration overlay
            Box(
                modifier = Modifier
                    .size(width = 84.dp, height = 60.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(AceColors.SurfaceElevated),
                contentAlignment = Alignment.Center
            ) {
                thumbnail?.let { bmp ->
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_play_arrow),
                        contentDescription = s.playDesc,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }

                if (item.durationMs > 0L) {
                    val formattedDuration = remember(item.durationMs) {
                        PrivateStorageManager.formatDurationMs(item.durationMs)
                    }
                    Text(
                        text = formattedDuration,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        color = Color.White,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color.Black.copy(alpha = 0.72f))
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                val formattedDate = remember(item.lastModifiedMs) {
                    formatTimestamp(item.lastModifiedMs)
                }
                Text(
                    text = formattedDate,
                    style = MaterialTheme.typography.titleMedium,
                    color = AceColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                val resText = if (item.height > 0 && item.width > 0) {
                    "${minOf(item.width, item.height)}p • "
                } else {
                    ""
                }
                val lensTag = when {
                    item.name.contains("_FRONT") -> s.lensFrontTag
                    item.name.contains("_BACK") -> s.lensBackTag
                    else -> ""
                }
                Text(
                    text = "$lensTag$resText${PrivateStorageManager.formatBytes(item.sizeBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = AceColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (item.isExportedToGallery) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = s.inGalleryBadge,
                        style = MaterialTheme.typography.labelMedium,
                        fontSize = 11.sp,
                        color = AceColors.SuccessGreen
                    )
                }
            }

            // Action icons: Save to Gallery, Emergency WhatsApp (optional), Share, Delete
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onExport,
                    enabled = !isExporting,
                    modifier = Modifier.size(32.dp)
                ) {
                    if (isExporting) {
                        CircularProgressIndicator(
                            color = AceColors.TextPrimary,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                    } else {
                        Icon(
                            painter = painterResource(
                                if (item.isExportedToGallery) R.drawable.ic_saved_done
                                else R.drawable.ic_save_gallery
                            ),
                            contentDescription = s.saveToGalleryDesc,
                            tint = if (item.isExportedToGallery) AceColors.SuccessGreen else AceColors.TextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                if (showEmergencyWhatsApp) {
                    IconButton(
                        onClick = onEmergencyWhatsApp,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_sos_shield),
                            contentDescription = s.sendSosWhatsAppDesc,
                            tint = AceColors.AmberFlash,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }

                IconButton(
                    onClick = onShare,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_share),
                        contentDescription = s.shareDesc,
                        tint = AceColors.TextSecondary,
                        modifier = Modifier.size(17.dp)
                    )
                }

                IconButton(
                    onClick = onDeleteClick,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_delete),
                        contentDescription = s.deleteDesc,
                        tint = AceColors.TextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

private fun formatTimestamp(ms: Long): String {
    val sdf = SimpleDateFormat("MMM d, HH:mm", Locale.US)
    return sdf.format(Date(ms))
}
