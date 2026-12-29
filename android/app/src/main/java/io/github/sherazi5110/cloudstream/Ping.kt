package io.github.sherazi5110.cloudstream

import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * How fast an extension's site or a stream answers (#156): the time until the first answer to a 1-byte request,
 * with the link's own headers. Any answer counts (a site behind Cloudflare answers 403 quickly but is up); none in
 * 8 s is "no answer". Results last for 5 minutes.
 */
object Ping {
    sealed interface Result
    object Running : Result
    data class Answered(val ms: Long, val code: Int) : Result
    object NoAnswer : Result

    /** By address; Compose redraws rows when one comes in. */
    val results = mutableStateMapOf<String, Result>()
    private val at = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val gate = Semaphore(4)
    private val client by lazy {
        com.lagradost.cloudstream3.app.baseClient.newBuilder().cookieJar(okhttp3.CookieJar.NO_COOKIES)
            .connectTimeout(8, TimeUnit.SECONDS).readTimeout(8, TimeUnit.SECONDS).callTimeout(8, TimeUnit.SECONDS)
            .followRedirects(true).build()
    }

    private fun fresh(url: String) = results[url] != null && System.currentTimeMillis() - (at[url] ?: 0) < 5 * 60_000

    /** Starts measuring the addresses not measured lately (the first [limit]). */
    fun start(urls: List<Pair<String, Map<String, String>>>, force: Boolean = false, limit: Int = 60) {
        urls.asSequence().filter { (u, _) -> u.startsWith("http://") || u.startsWith("https://") }
            .distinctBy { it.first }.filter { force || !fresh(it.first) }.take(limit).forEach { (url, headers) ->
                if (results[url] == Running) return@forEach
                results[url] = Running; at[url] = System.currentTimeMillis()
                // The result goes in on the main thread: the lists read the map while drawing.
                App.scope.launch(Dispatchers.Main) { results[url] = gate.withPermit { measure(url, headers) }; at[url] = System.currentTimeMillis() }
            }
    }

    private suspend fun measure(url: String, headers: Map<String, String>): Result = withContext(Dispatchers.IO) {
        runCatching {
            val b = Request.Builder().url(url).header("Range", "bytes=0-0")
            headers.forEach { (k, v) -> runCatching { b.header(k, v) } }
            val t0 = System.nanoTime()
            client.newCall(b.build()).execute().use { r -> Answered((System.nanoTime() - t0) / 1_000_000, r.code) }
        }.getOrDefault(NoAnswer)
    }

    /** For "Fastest first": answered ones by time, then not yet measured, then those that didn't answer. */
    fun order(url: String): Long = when (val r = results[url]) {
        is Answered -> if (failed(r)) Long.MAX_VALUE - 2 else r.ms
        NoAnswer -> Long.MAX_VALUE
        else -> Long.MAX_VALUE - 1
    }

    /**
     * "120 ms", "No answer", or null while not measured. [strict] (a stream, not a site): an error answer (403,
     * 404, 5xx) is shown as the error, not as a quick ping, since the video won't play (#161: green but broken).
     */
    fun label(r: Result?, strict: Boolean = false): String? = when (r) {
        null -> null
        Running -> "…"
        NoAnswer -> "No answer"
        is Answered -> if (strict && failed(r)) "Error ${r.code}" else "${r.ms} ms"
    }

    /** An error answer: the server is there but won't give the video. */
    fun failed(r: Result?): Boolean = r is Answered && r.code >= 400 && r.code != 416
}
