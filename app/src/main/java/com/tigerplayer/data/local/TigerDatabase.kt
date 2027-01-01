package com.tigerplayer.data.local

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.withTransaction
import com.tigerplayer.data.local.dao.AudioDeviceDao
import com.tigerplayer.data.local.dao.MusicFolderDao
import com.tigerplayer.data.local.dao.PendingScrobbleDao
import com.tigerplayer.data.local.dao.PlaylistDao
import com.tigerplayer.data.local.dao.TigerDao
import com.tigerplayer.data.local.entity.ArtistCacheEntity
import com.tigerplayer.data.local.entity.AudioDeviceEntity
import com.tigerplayer.data.local.entity.CachedTrackEntity // NEW
import com.tigerplayer.data.local.entity.DevicePresetEntity
import com.tigerplayer.data.local.entity.MusicFolderEntity
import com.tigerplayer.data.local.entity.PendingScrobbleEntity
import com.tigerplayer.data.local.entity.PlaybackHistoryEntity
import com.tigerplayer.data.local.entity.PlaylistEntity
import com.tigerplayer.data.local.entity.PlaylistTrackCrossRef
import com.tigerplayer.data.local.entity.SmartPlaylistEntity
import com.tigerplayer.data.local.entity.LyricsCacheEntity
import com.tigerplayer.data.local.entity.WaveformCacheEntity

@Database(
    entities = [
        PlaybackHistoryEntity::class,
        ArtistCacheEntity::class,
        PlaylistEntity::class,
        PlaylistTrackCrossRef::class,
        WaveformCacheEntity::class,
        CachedTrackEntity::class, // <-- Added
        LyricsCacheEntity::class, // 2. Add it to the array
        MusicFolderEntity::class, // <-- Added for custom music folders (issue #50)
        AudioDeviceEntity::class, // <-- Added for audio devices & history (issue #300)
        DevicePresetEntity::class, // <-- Added for per-device EQ presets (issue #300)
        PendingScrobbleEntity::class, // <-- Added for offline Last.fm scrobble queue (issue #62)
        SmartPlaylistEntity::class // <-- Added for rule-based smart playlists (issue #68)
    ],
    version = 20, // <-- Bumped to 20 for cached_tracks.albumArtist (issue #600)
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 11, to = 12),
        AutoMigration(from = 12, to = 13),
        AutoMigration(from = 13, to = 14),
        AutoMigration(from = 14, to = 15),
        AutoMigration(from = 15, to = 16),
        AutoMigration(from = 16, to = 17),
        AutoMigration(from = 17, to = 18),
        AutoMigration(from = 18, to = 19),
        AutoMigration(from = 19, to = 20)
    ]
)
@TypeConverters(Converters::class)
abstract class TigerDatabase : RoomDatabase() {
    abstract fun tigerDao(): TigerDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun musicFolderDao(): MusicFolderDao
    abstract fun audioDeviceDao(): AudioDeviceDao
    abstract fun pendingScrobbleDao(): PendingScrobbleDao

    open suspend fun <R> runInTransaction(block: suspend () -> R): R = withTransaction(block)
}
