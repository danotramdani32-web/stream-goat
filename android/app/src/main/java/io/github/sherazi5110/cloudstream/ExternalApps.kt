package io.github.sherazi5110.cloudstream

import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Hands a video to another app (#161): a player (MX Player, VLC, Just Player…) or a download manager (ADM, 1DM…).
 * Android's chooser asks which app. The link's headers go along the way those apps read them (MX Player's
 * "headers", plus the user agent and referrer on their own).
 */
object ExternalApps {
    fun play(context: Context, url: String, headers: Map<String, String>, title: String?): Boolean =
        open(context, url, headers, title, "video/*", "Play with")

    fun download(context: Context, url: String, headers: Map<String, String>, title: String?): Boolean =
        open(context, url, headers, title, null, "Download with")

    private fun open(context: Context, url: String, headers: Map<String, String>, title: String?, mime: String?, prompt: String): Boolean {
        val uri = Uri.parse(url)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            if (mime != null) setDataAndType(uri, mime) else data = uri
            title?.let { putExtra("title", it); putExtra(Intent.EXTRA_TITLE, it) }
            if (headers.isNotEmpty()) {
                putExtra("headers", headers.flatMap { listOf(it.key, it.value) }.toTypedArray())
                headers.entries.firstOrNull { it.key.equals("User-Agent", true) }?.let { putExtra("User-Agent", it.value); putExtra("http-user-agent", it.value) }
                headers.entries.firstOrNull { it.key.equals("Referer", true) }?.let { putExtra("Referer", it.value); putExtra("referer", it.value) }
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, prompt).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(chooser) }.onFailure { App.toast("No app on this device can open it") }.isSuccess
    }
}
