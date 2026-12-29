package com.tigerplayer.data.remote

import android.net.Uri
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * Minimal Media3 HTTP [DataSource] backed by TigerPlayer's OkHttp client so ExoPlayer
 * streaming and HTTP redirects obey the exact same HTTPS-by-default and consented Navidrome
 * cleartext policy enforced by [com.tigerplayer.di.ConsentedNavidromeCleartextInterceptor]
 * (issue #549).
 */
@UnstableApi
class ConsentedOkHttpDataSource(
    private val client: OkHttpClient
) : BaseDataSource(/* isNetwork = */ true) {

    class Factory(private val client: OkHttpClient) : DataSource.Factory {
        override fun createDataSource(): DataSource = ConsentedOkHttpDataSource(client)
    }

    private var activeUri: Uri? = null
    private var response: Response? = null
    private var inputStream: InputStream? = null
    private var bytesRemaining: Long = C.LENGTH_UNSET.toLong()
    private var opened = false

    override fun open(dataSpec: DataSpec): Long {
        if (opened) {
            close()
        }
        if (dataSpec.position < 0L) {
            throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
        }
        activeUri = dataSpec.uri
        transferInitializing(dataSpec)

        // Zero-length open requires no HTTP request and avoids malformed Range headers (RFC 9110).
        if (dataSpec.length == 0L) {
            bytesRemaining = 0L
            opened = true
            transferStarted(dataSpec)
            return 0L
        }

        val requestBuilder = try {
            Request.Builder().url(dataSpec.uri.toString())
        } catch (e: IllegalArgumentException) {
            throw IOException("Invalid media URI", e)
        }
        dataSpec.httpRequestHeaders.forEach { (name, value) ->
            requestBuilder.header(name, value)
        }
        if (!dataSpec.isFlagSet(DataSpec.FLAG_ALLOW_GZIP)) {
            requestBuilder.header("Accept-Encoding", "identity")
        }
        val rangeHeader = buildRangeHeader(dataSpec.position, dataSpec.length)
        if (rangeHeader != null) {
            requestBuilder.header("Range", rangeHeader)
        }

        val callResponse = client.newCall(requestBuilder.build()).execute()
        response = callResponse
        activeUri = callResponse.request.url.toString().toUri()
        val code = callResponse.code

        if (code == HTTP_RANGE_NOT_SATISFIABLE) {
            val documentSize = parseContentRangeSize(callResponse.header("Content-Range"))
            closeQuietly()
            if (documentSize != C.LENGTH_UNSET.toLong() && dataSpec.position == documentSize) {
                bytesRemaining = 0L
                opened = true
                transferStarted(dataSpec)
                return 0L
            }
            throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
        }

        if (!callResponse.isSuccessful) {
            val message = callResponse.message
            val headers = callResponse.headers.toMultimap()
            closeQuietly()
            throw HttpDataSource.InvalidResponseCodeException(
                code,
                message,
                null,
                headers,
                dataSpec,
                ByteArray(0)
            )
        }

        val body = callResponse.body
            ?: run {
                closeQuietly()
                throw IOException("Empty HTTP response body opening media stream")
            }

        val stream = try {
            body.byteStream()
        } catch (e: Exception) {
            closeQuietly()
            throw IOException("Failed to open response stream", e)
        }
        inputStream = stream

        val contentLength = body.contentLength()
        // If the server ignored Range and returned 200 OK for a positive offset, skip to position.
        var skippedBytes = 0L
        if (code == HTTP_OK && dataSpec.position > 0L) {
            try {
                skippedBytes = skipFully(stream, dataSpec.position)
            } catch (e: IOException) {
                closeQuietly()
                throw e
            }
        }

        val availableFromServer = if (contentLength >= 0L) {
            (contentLength - skippedBytes).coerceAtLeast(0L)
        } else {
            C.LENGTH_UNSET.toLong()
        }
        bytesRemaining = when {
            dataSpec.length != C.LENGTH_UNSET.toLong() && availableFromServer != C.LENGTH_UNSET.toLong() ->
                minOf(dataSpec.length, availableFromServer)
            dataSpec.length != C.LENGTH_UNSET.toLong() -> dataSpec.length
            else -> availableFromServer
        }

        opened = true
        transferStarted(dataSpec)
        return bytesRemaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        val stream = inputStream ?: throw IOException("DataSource is not open")

        val toRead = if (bytesRemaining == C.LENGTH_UNSET.toLong()) {
            length
        } else {
            minOf(length.toLong(), bytesRemaining).toInt()
        }
        val readCount = stream.read(buffer, offset, toRead)
        if (readCount == -1) {
            return C.RESULT_END_OF_INPUT
        }
        if (bytesRemaining != C.LENGTH_UNSET.toLong()) {
            bytesRemaining -= readCount.toLong()
        }
        bytesTransferred(readCount)
        return readCount
    }

    override fun getUri(): Uri? = activeUri

    override fun close() {
        activeUri = null
        closeQuietly()
        if (opened) {
            opened = false
            transferEnded()
        }
    }

    private fun skipFully(stream: InputStream, bytesToSkip: Long): Long {
        var remaining = bytesToSkip
        val discard = ByteArray(SKIP_BUFFER_SIZE)
        while (remaining > 0L) {
            val read = stream.read(discard, 0, minOf(discard.size.toLong(), remaining).toInt())
            if (read == -1) {
                throw DataSourceException(
                    EOFException("Stream ended before requested offset"),
                    PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE
                )
            }
            remaining -= read.toLong()
        }
        return bytesToSkip
    }

    private fun closeQuietly() {
        try {
            inputStream?.close()
        } catch (_: IOException) {
            // Best-effort close
        } finally {
            inputStream = null
        }
        try {
            response?.close()
        } catch (_: Exception) {
            // Best-effort close
        } finally {
            response = null
        }
        bytesRemaining = C.LENGTH_UNSET.toLong()
    }

    internal companion object {
        const val HTTP_OK = 200
        const val HTTP_RANGE_NOT_SATISFIABLE = 416
        const val SKIP_BUFFER_SIZE = 4096
        val CONTENT_RANGE_TOTAL_REGEX = Regex("""bytes\s+(?:\d+-\d+|\*)/(\d+)""", RegexOption.IGNORE_CASE)

        internal fun buildRangeHeader(position: Long, length: Long): String? {
            if (length == 0L || (position == 0L && length == C.LENGTH_UNSET.toLong())) return null
            return if (length != C.LENGTH_UNSET.toLong() && length > 0L) {
                val endInclusive = if (length - 1L <= Long.MAX_VALUE - position) {
                    position + length - 1L
                } else {
                    Long.MAX_VALUE
                }
                "bytes=$position-$endInclusive"
            } else {
                "bytes=$position-"
            }
        }

        fun parseContentRangeSize(header: String?): Long {
            val match = header?.let { CONTENT_RANGE_TOTAL_REGEX.matchEntire(it.trim()) } ?: return C.LENGTH_UNSET.toLong()
            return match.groupValues[1].toLongOrNull() ?: C.LENGTH_UNSET.toLong()
        }
    }
}
