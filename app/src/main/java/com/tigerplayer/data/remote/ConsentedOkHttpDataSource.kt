package com.tigerplayer.data.remote

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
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
        activeUri = dataSpec.uri
        transferInitializing(dataSpec)

        val requestBuilder = Request.Builder()
            .url(dataSpec.uri.toString())
        dataSpec.httpRequestHeaders.forEach { (name, value) ->
            requestBuilder.header(name, value)
        }
        val rangeHeader = buildRangeHeader(dataSpec.position, dataSpec.length)
        if (rangeHeader != null) {
            requestBuilder.header("Range", rangeHeader)
        }

        val callResponse = client.newCall(requestBuilder.build()).execute()
        response = callResponse
        if (!callResponse.isSuccessful) {
            val code = callResponse.code
            closeQuietly()
            throw IOException("HTTP $code opening media stream")
        }

        val body = callResponse.body
            ?: run {
                closeQuietly()
                throw IOException("Empty HTTP response body opening media stream")
            }

        inputStream = body.byteStream()
        bytesRemaining = when {
            dataSpec.length != C.LENGTH_UNSET.toLong() -> dataSpec.length
            body.contentLength() >= 0L -> body.contentLength()
            else -> C.LENGTH_UNSET.toLong()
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
            if (bytesRemaining != C.LENGTH_UNSET.toLong() && bytesRemaining != 0L) {
                throw IOException("Unexpected end of stream")
            }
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

    private companion object {
        fun buildRangeHeader(position: Long, length: Long): String? {
            if (position == 0L && length == C.LENGTH_UNSET.toLong()) return null
            return if (length != C.LENGTH_UNSET.toLong()) {
                "bytes=$position-${position + length - 1}"
            } else {
                "bytes=$position-"
            }
        }
    }
}
