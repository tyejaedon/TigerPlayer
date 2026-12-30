package com.tigerplayer.data.repository

import android.util.Log
import com.tigerplayer.data.remote.api.NavidromeApiService
import com.tigerplayer.data.remote.api.RemotePlaylist
import com.tigerplayer.data.remote.api.RemoteTrack
import com.tigerplayer.utils.NavidromeSecurity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NavidromeRepository @Inject constructor(
    private val apiService: NavidromeApiService
) {
    // Cache the payload in memory so we don't recalculate MD5s constantly
    private var cachedAuthMap: Map<String, String>? = null
    private var currentCredentialFingerprint: Int? = null

    private fun getAuthMap(username: String, pass: String): Map<String, String> {
        val credentialFingerprint = 31 * username.hashCode() + pass.hashCode()

        // Return cache only when both username and password fingerprint match.
        if (cachedAuthMap != null && currentCredentialFingerprint == credentialFingerprint) {
            return cachedAuthMap!!
        }

        val payload = NavidromeSecurity.generateAuthPayload(username, pass)
        cachedAuthMap = mapOf(
            "u" to payload.u,
            "t" to payload.t,
            "s" to payload.s,
            "v" to payload.v,
            "c" to payload.c,
            "f" to "json"
        )
        currentCredentialFingerprint = credentialFingerprint
        return cachedAuthMap!!
    }

    /**
     * 1. The Ping: Connection Ritual
     * Verifies if the server at the given URL is alive and accepts our credentials.
     */
    suspend fun pingServer(username: String, pass: String): Result<Boolean> = withContext(Dispatchers.IO) {
        try {
            val response = apiService.ping(getAuthMap(username, pass))
            val subResponse = response.body()?.subsonicResponse

            if (response.isSuccessful && subResponse?.status == "ok") {
                Result.success(true)
            } else {
                val error = subResponse?.error?.message ?: "Server rejected the ritual"
                Result.failure(Exception(error))
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * 2. The Great Archive Fetch: Summons songs for the Unified Library.
     * Using 'getRandomSongs' is the fastest way to populate the library
     * with a large chunk of your remote archives.
     */
    suspend fun getAllRemoteTracks(username: String, pass: String): Result<List<RemoteTrack>> = withContext(Dispatchers.IO) {
        try {
            // Fetching up to 500 songs for a robust "Discover" experience
            val response = apiService.getRandomSongs(getAuthMap(username, pass), size = 500)
            val data = response.body()?.subsonicResponse

            if (response.isSuccessful && data?.status == "ok") {
                Result.success(data.randomSongs?.song ?: emptyList())
            } else {
                Log.e("NavidromeRepo", "Failed to reach archives: ${response.code()}")
                Result.failure(Exception("Could not reach the remote archives"))
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * 3. Fetch Remote Playlists
     * Summons all playlists created by the user on the Navidrome server.
     */
    suspend fun getRemotePlaylists(username: String, pass: String): Result<List<RemotePlaylist>> = withContext(Dispatchers.IO) {
        try {
            val response = apiService.getPlaylists(getAuthMap(username, pass))
            val data = response.body()?.subsonicResponse

            if (response.isSuccessful && data?.status == "ok") {
                Result.success(data.playlists?.playlist ?: emptyList())
            } else {
                Result.failure(Exception("Remote collections are currently unreachable"))
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * 4. Fetch Tracks for a specific Playlist
     */
    suspend fun getRemotePlaylistTracks(playlistId: String, username: String, pass: String): Result<List<RemoteTrack>> = withContext(Dispatchers.IO) {
        try {
            val response = apiService.getPlaylistTracks(getAuthMap(username, pass), playlistId)
            val data = response.body()?.subsonicResponse

            if (response.isSuccessful && data?.status == "ok") {
                // Navidrome wraps playlist tracks in an 'entry' list
                Result.success(data.playlist?.entry ?: emptyList())
            } else {
                Result.failure(Exception("Failed to decrypt remote playlist entries"))
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}