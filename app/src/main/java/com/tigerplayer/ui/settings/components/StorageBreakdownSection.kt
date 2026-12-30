package com.tigerplayer.ui.settings.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tigerplayer.R
import com.tigerplayer.data.model.StorageBreakdown
import com.tigerplayer.ui.coverscreen.CoverScreenTestTags
import com.tigerplayer.ui.theme.TigerCyberCyan
import com.tigerplayer.ui.theme.TigerNeonOrange
import com.tigerplayer.ui.theme.TigerNeonRed
import com.tigerplayer.ui.theme.TigerSpectralViolet
import com.tigerplayer.ui.theme.TigerToxicLime

@Composable
fun StorageBreakdownSection(
    breakdown: StorageBreakdown,
    accent: Color,
    onRefresh: () -> Unit,
    onClearArtwork: () -> Unit,
    onClearOtherCache: () -> Unit,
    onClearExternalCache: () -> Unit,
    onClearLyrics: () -> Unit,
    onClearArtists: () -> Unit,
    onClearWaveforms: () -> Unit,
    onRequestPurgeAll: () -> Unit,
    modifier: Modifier = Modifier,
    isCompact: Boolean = false
) {
    val filesRes = if (isCompact) R.string.storage_subtitle_files else R.string.storage_subtitle_cached_files
    val rowsRes = if (isCompact) R.string.storage_subtitle_rows else R.string.storage_subtitle_db_rows
    val playlistsRes = if (isCompact) R.string.storage_subtitle_playlists_compact else R.string.storage_subtitle_playlists_full

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                horizontal = if (isCompact) 14.dp else 16.dp,
                vertical = if (isCompact) 10.dp else 16.dp
            ),
        verticalArrangement = Arrangement.spacedBy(if (isCompact) 10.dp else 16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.storage_total_header),
                    style = MaterialTheme.typography.labelSmall,
                    color = accent,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp
                )
                if (!isCompact) {
                    Spacer(modifier = Modifier.height(4.dp))
                }
                Text(
                    text = breakdown.formattedTotalAppSize,
                    style = if (isCompact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Black
                )
                Text(
                    text = stringResource(R.string.storage_temp_cache, breakdown.formattedTotalCacheSize),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            IconButton(
                onClick = onRefresh,
                modifier = Modifier
                    .then(if (isCompact) Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp) else Modifier)
                    .testTag(CoverScreenTestTags.SETTINGS_STORAGE_REFRESH)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = stringResource(R.string.storage_refresh_cd),
                    tint = accent
                )
            }
        }

        StorageBreakdownBar(breakdown = breakdown)

        val rowEntries = listOf(
            StorageRowSpec(
                title = stringResource(R.string.storage_cat_artwork),
                subtitle = stringResource(filesRes, breakdown.artwork.formattedSize, breakdown.artwork.itemCount ?: 0),
                color = TigerCyberCyan,
                onClear = if (breakdown.artwork.sizeBytes > 0) onClearArtwork else null
            ),
            StorageRowSpec(
                title = stringResource(R.string.storage_cat_other_cache),
                subtitle = stringResource(R.string.storage_subtitle_files, breakdown.otherCache.formattedSize, breakdown.otherCache.itemCount ?: 0),
                color = TigerCyberCyan.copy(alpha = 0.72f),
                onClear = if (breakdown.otherCache.sizeBytes > 0) onClearOtherCache else null
            ),
            StorageRowSpec(
                title = stringResource(R.string.storage_cat_external_cache),
                subtitle = stringResource(R.string.storage_subtitle_files, breakdown.externalCache.formattedSize, breakdown.externalCache.itemCount ?: 0),
                color = TigerCyberCyan.copy(alpha = 0.52f),
                onClear = if (breakdown.externalCache.sizeBytes > 0) onClearExternalCache else null
            ),
            StorageRowSpec(
                title = stringResource(R.string.storage_cat_lyrics),
                subtitle = stringResource(rowsRes, breakdown.lyrics.formattedSize, breakdown.lyrics.itemCount ?: 0),
                color = TigerNeonOrange,
                onClear = if ((breakdown.lyrics.itemCount ?: 0) > 0) onClearLyrics else null
            ),
            StorageRowSpec(
                title = stringResource(R.string.storage_cat_artists),
                subtitle = stringResource(rowsRes, breakdown.artists.formattedSize, breakdown.artists.itemCount ?: 0),
                color = TigerSpectralViolet,
                onClear = if ((breakdown.artists.itemCount ?: 0) > 0) onClearArtists else null
            ),
            StorageRowSpec(
                title = stringResource(R.string.storage_cat_waveforms),
                subtitle = stringResource(rowsRes, breakdown.waveforms.formattedSize, breakdown.waveforms.itemCount ?: 0),
                color = TigerToxicLime,
                onClear = if ((breakdown.waveforms.itemCount ?: 0) > 0) onClearWaveforms else null
            ),
            StorageRowSpec(
                title = stringResource(R.string.storage_cat_database_main),
                subtitle = stringResource(playlistsRes, breakdown.databaseMain.formattedSize),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                onClear = null,
                isProtected = true
            ),
            StorageRowSpec(
                title = stringResource(R.string.storage_cat_database_journal),
                subtitle = stringResource(R.string.storage_subtitle_wal, breakdown.databaseJournal.formattedSize),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.42f),
                onClear = null,
                isProtected = true
            ),
            StorageRowSpec(
                title = stringResource(R.string.storage_cat_app_files),
                subtitle = stringResource(R.string.storage_subtitle_files, breakdown.appFiles.formattedSize, breakdown.appFiles.itemCount ?: 0),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.30f),
                onClear = null,
                isProtected = true
            ),
            StorageRowSpec(
                title = stringResource(R.string.storage_cat_shared_prefs),
                subtitle = stringResource(R.string.storage_subtitle_files, breakdown.sharedPrefs.formattedSize, breakdown.sharedPrefs.itemCount ?: 0),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.30f),
                onClear = null,
                isProtected = true
            )
        )

        rowEntries.forEachIndexed { index, spec ->
            StorageCategoryRow(
                title = spec.title,
                subtitle = spec.subtitle,
                color = spec.color,
                onClear = spec.onClear,
                isProtected = spec.isProtected,
                isCompact = isCompact
            )
            if (!isCompact && index < rowEntries.lastIndex) {
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                )
            }
        }

        if (!isCompact) {
            Spacer(modifier = Modifier.height(4.dp))
        }

        val purgeButtonLabel = if (breakdown.estimatedPurgeableDbBytes > 0L) {
            stringResource(R.string.storage_purge_all_with_est, breakdown.formattedPurgeableDiskSize, breakdown.formattedEstimatedDbSize)
        } else {
            stringResource(R.string.storage_purge_all_disk, breakdown.formattedPurgeableDiskSize)
        }
        OutlinedButton(
            onClick = onRequestPurgeAll,
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isCompact) {
                        Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .minimumInteractiveComponentSize()
                    } else {
                        Modifier
                    }
                )
                .testTag(CoverScreenTestTags.SETTINGS_STORAGE_PURGE_ALL),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = TigerNeonRed),
            shape = RoundedCornerShape(if (isCompact) 10.dp else 12.dp),
            enabled = breakdown.hasPurgeableItems
        ) {
            Icon(
                imageVector = Icons.Rounded.DeleteSweep,
                contentDescription = null,
                modifier = Modifier.size(if (isCompact) 16.dp else 18.dp)
            )
            Spacer(modifier = Modifier.width(if (isCompact) 6.dp else 8.dp))
            Text(
                text = purgeButtonLabel,
                fontSize = if (isCompact) 11.sp else MaterialTheme.typography.labelLarge.fontSize,
                fontWeight = FontWeight.Black,
                letterSpacing = if (isCompact) 0.sp else 0.5.sp,
                textAlign = if (isCompact) TextAlign.Center else TextAlign.Start
            )
        }
    }
}

private data class StorageRowSpec(
    val title: String,
    val subtitle: String,
    val color: Color,
    val onClear: (() -> Unit)?,
    val isProtected: Boolean = false
)

@Composable
fun PurgeCachesDialog(
    breakdown: StorageBreakdown,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    isCompact: Boolean = false
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.storage_purge_dialog_title),
                style = if (isCompact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Black,
                letterSpacing = 1.sp
            )
        },
        text = {
            Text(
                text = if (breakdown.estimatedPurgeableDbBytes > 0L) {
                    stringResource(
                        R.string.storage_purge_dialog_body_with_est,
                        breakdown.formattedPurgeableDiskSize,
                        breakdown.formattedEstimatedDbSize
                    )
                } else {
                    stringResource(
                        R.string.storage_purge_dialog_body,
                        breakdown.formattedPurgeableDiskSize
                    )
                },
                style = if (isCompact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = TigerNeonRed)
            ) {
                Text(
                    text = stringResource(R.string.storage_purge_dialog_confirm),
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.storage_purge_dialog_cancel),
                    fontWeight = if (isCompact) FontWeight.Bold else FontWeight.Medium
                )
            }
        }
    )
}

@Composable
internal fun StorageBreakdownBar(
    breakdown: StorageBreakdown,
    modifier: Modifier = Modifier
) {
    // Plot only mutually exclusive physical disk categories so segment weights never exceed 1.0f.
    val total = breakdown.totalMeasuredDiskBytes.coerceAtLeast(1L).toFloat()
    val artworkWeight = (breakdown.artwork.sizeBytes / total).coerceIn(0f, 1f)
    val otherCacheWeight = (breakdown.otherCache.sizeBytes / total).coerceIn(0f, 1f)
    val externalCacheWeight = (breakdown.externalCache.sizeBytes / total).coerceIn(0f, 1f)
    val dbMainWeight = (breakdown.databaseMain.sizeBytes / total).coerceIn(0f, 1f)
    val dbJournalWeight = (breakdown.databaseJournal.sizeBytes / total).coerceIn(0f, 1f)
    val filesAndPrefsWeight = ((breakdown.appFiles.sizeBytes + breakdown.sharedPrefs.sizeBytes) / total).coerceIn(0f, 1f)

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
        ) {
            if (artworkWeight > 0.005f) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .weight(artworkWeight)
                        .background(TigerCyberCyan)
                )
            }
            if (otherCacheWeight > 0.005f) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .weight(otherCacheWeight)
                        .background(TigerCyberCyan.copy(alpha = 0.72f))
                )
            }
            if (externalCacheWeight > 0.005f) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .weight(externalCacheWeight)
                        .background(TigerCyberCyan.copy(alpha = 0.52f))
                )
            }
            if (dbMainWeight > 0.005f) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .weight(dbMainWeight)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
                )
            }
            if (dbJournalWeight > 0.005f) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .weight(dbJournalWeight)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.42f))
                )
            }
            if (filesAndPrefsWeight > 0.005f) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .weight(filesAndPrefsWeight)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.30f))
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Legend (colors match physical disk category row dots; Orange/Violet/Lime remain exclusive to ~est. DB rows)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            StorageLegendItem(color = TigerCyberCyan, label = stringResource(R.string.storage_legend_artwork))
            StorageLegendItem(color = TigerCyberCyan.copy(alpha = 0.72f), label = stringResource(R.string.storage_legend_temp_cache))
            StorageLegendItem(color = TigerCyberCyan.copy(alpha = 0.52f), label = stringResource(R.string.storage_legend_external))
            StorageLegendItem(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f), label = stringResource(R.string.storage_legend_database))
            StorageLegendItem(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.42f), label = stringResource(R.string.storage_legend_journal))
            StorageLegendItem(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.30f), label = stringResource(R.string.storage_legend_files_prefs))
        }
    }
}

@Composable
private fun StorageLegendItem(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun StorageCategoryRow(
    title: String,
    subtitle: String,
    color: Color,
    onClear: (() -> Unit)?,
    isProtected: Boolean = false,
    isCompact: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(if (isCompact) 8.dp else 10.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Spacer(modifier = Modifier.width(if (isCompact) 10.dp else 12.dp))
            Column {
                Text(
                    text = title,
                    style = if (isCompact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold
                )
                if (!isCompact) {
                    Spacer(modifier = Modifier.height(2.dp))
                }
                Text(
                    text = subtitle,
                    style = if (isCompact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (onClear != null) {
            TextButton(onClick = onClear) {
                Text(
                    text = stringResource(R.string.storage_clear),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.error
                )
            }
        } else if (isProtected) {
            Text(
                text = stringResource(R.string.storage_protected),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        } else {
            Text(
                text = stringResource(R.string.storage_empty),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
    }
}
