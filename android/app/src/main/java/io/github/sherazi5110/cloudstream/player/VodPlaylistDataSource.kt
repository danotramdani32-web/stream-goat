package io.github.sherazi5110.cloudstream.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener

/**
 * ExoPlayer's reads, with a film's HLS playlist that doesn't say it has ended (NetMirror) given its end marker, as the
 * proxy does for VLC ([io.github.sherazi5110.cloudstream.StreamProxy.vodEnd]). Without it ExoPlayer took the film for
 * a live stream and reloaded the playlist every few seconds; once the address's token ran out (a few minutes) the
 * reloads failed and the video stopped. Anything that doesn't start with #EXTM3U passes through untouched.
 */
@OptIn(UnstableApi::class)
class VodPlaylistDataSource(private val upstream: DataSource) : DataSource {
    class Factory(private val upstream: DataSource.Factory) : DataSource.Factory {
        override fun createDataSource(): DataSource = VodPlaylistDataSource(upstream.createDataSource())
    }

    private var head: ByteArray = ByteArray(0)   // bytes already read from upstream (or the rewritten playlist)
    private var headPos = 0
    private var whole = false                    // head is everything (a rewritten playlist): don't read upstream after it

    override fun addTransferListener(transferListener: TransferListener) = upstream.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        val length = upstream.open(dataSpec)
        head = ByteArray(0); headPos = 0; whole = false
        // Only a whole file from its start can be a playlist (segments are often read in ranges).
        if (dataSpec.position != 0L) return length
        val start = readUpTo(16)
        val text = String(start, Charsets.UTF_8).trimStart('\uFEFF', ' ', '\r', '\n')
        if (!text.startsWith("#EXTM3U")) { head = start; return length }
        val rest = java.io.ByteArrayOutputStream().apply { write(start) }
        val buf = ByteArray(16 * 1024)
        while (rest.size() < 8 * 1024 * 1024) {
            val n = upstream.read(buf, 0, buf.size)
            if (n == C.RESULT_END_OF_INPUT) break
            rest.write(buf, 0, n)
        }
        val playlist = rest.toString("UTF-8")
        val fixed = runCatching { io.github.sherazi5110.cloudstream.StreamProxy.vodEnd(playlist) }.getOrDefault(playlist)
        head = fixed.toByteArray(Charsets.UTF_8); whole = true
        return head.size.toLong()
    }

    private fun readUpTo(n: Int): ByteArray {
        val out = ByteArray(n); var got = 0
        while (got < n) {
            val r = upstream.read(out, got, n - got)
            if (r == C.RESULT_END_OF_INPUT) break
            got += r
        }
        return out.copyOf(got)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (headPos < head.size) {
            val n = minOf(length, head.size - headPos)
            System.arraycopy(head, headPos, buffer, offset, n)
            headPos += n
            return n
        }
        return if (whole) C.RESULT_END_OF_INPUT else upstream.read(buffer, offset, length)
    }

    override fun getUri(): Uri? = upstream.uri
    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders
    override fun close() { head = ByteArray(0); headPos = 0; whole = false; upstream.close() }
}
