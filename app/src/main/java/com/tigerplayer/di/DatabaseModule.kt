package com.tigerplayer.di

import android.content.Context
import androidx.room.Room
import com.tigerplayer.data.local.TigerDatabase
import com.tigerplayer.data.local.dao.AudioDeviceDao
import com.tigerplayer.data.local.dao.MusicFolderDao
import com.tigerplayer.data.local.dao.PendingScrobbleDao
import com.tigerplayer.data.local.dao.PlaylistDao
import com.tigerplayer.data.local.dao.TigerDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    const val DATABASE_NAME = "tiger_player_vault.db"

    @Provides
    @Singleton
    fun provideTigerDatabase(
        @ApplicationContext context: Context
    ): TigerDatabase {
        return Room.databaseBuilder(
            context,
            TigerDatabase::class.java,
            DATABASE_NAME
        )
            .build()
    }

    @Provides
    fun provideTigerDao(database: TigerDatabase): TigerDao {
        return database.tigerDao()
    }

    @Provides
    fun providePlaylistDao(database: TigerDatabase): PlaylistDao {
        return database.playlistDao()
    }

    @Provides
    fun provideMusicFolderDao(database: TigerDatabase): MusicFolderDao {
        return database.musicFolderDao()
    }

    @Provides
    fun provideAudioDeviceDao(database: TigerDatabase): AudioDeviceDao {
        return database.audioDeviceDao()
    }

    @Provides
    fun providePendingScrobbleDao(database: TigerDatabase): PendingScrobbleDao {
        return database.pendingScrobbleDao()
    }
}