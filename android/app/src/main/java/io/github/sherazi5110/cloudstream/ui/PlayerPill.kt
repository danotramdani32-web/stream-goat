package io.github.sherazi5110.cloudstream.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type

/**
 * What's playing, in a pill: round picture with the progress around it, the title and who made it, play/pause and
 * close as their own buttons (the remote reaches each). Tap the pill to open the player. Used at the top of the
 * YouTube and Podcasts sections on tablets and TVs, and at the bottom of Podcasts on phones.
 */
@Composable
fun PlayerPill(
    art: String?,
    title: String,
    subtitle: String,
    progress: Float,
    playing: Boolean,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    extra: (@Composable () -> Unit)? = null,
    maxWidth: Dp = 420.dp,
) {
    val accent = Palette.accent
    ActionRow(onClick = onOpen, modifier = modifier.widthIn(max = maxWidth).height(56.dp).barGlass(RoundedCornerShape(50)),
        shape = RoundedCornerShape(50), padding = androidx.compose.foundation.layout.PaddingValues(start = 6.dp, end = 6.dp),
        actions = {
            extra?.invoke()
            IconAction(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playing) "Pause" else "Play") { onToggle() }
            IconAction(Icons.Filled.Close, "Close") { onClose() }
        }) {
        Box(Modifier.size(44.dp).drawBehind {
            val stroke = 2.5.dp.toPx()
            drawCircle(Color.White.copy(alpha = 0.14f), style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
            drawArc(accent, -90f, 360f * progress.coerceIn(0f, 1f), false,
                style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round))
        }.padding(4.dp)) {
            NetImage(art, Modifier.fillMaxSize().clip(CircleShape).background(Palette.surfaceHigh, CircleShape))
        }
        Column(Modifier.weight(1f, fill = false).padding(start = 10.dp, end = 4.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Palette.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = Palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * The remote's media keys (Play/Pause, Play, Pause, Next, Previous, Fast-forward, Rewind) for what plays outside the
 * video players: the song in Music, the episode in Podcasts and the YouTube video in its pill. The video players
 * handle their own keys. Returns true when the key was used.
 */
internal fun mediaKey(e: androidx.compose.ui.input.key.KeyEvent): Boolean {
    if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return false
    if (Nav.top is Screen.Player || Nav.top is Screen.WebPlayer || Nav.top is Screen.YtWatch) return false
    val k = e.key
    val music = io.github.sherazi5110.cloudstream.Music
    val pod = io.github.sherazi5110.cloudstream.PodcastPlayer
    fun toggle(playing: Boolean, t: () -> Unit) = when (k) {
        androidx.compose.ui.input.key.Key.MediaPlay -> { if (!playing) t(); true }
        androidx.compose.ui.input.key.Key.MediaPause -> { if (playing) t(); true }
        else -> { t(); true }
    }
    val isToggle = k == androidx.compose.ui.input.key.Key.MediaPlayPause || k == androidx.compose.ui.input.key.Key.MediaPlay ||
        k == androidx.compose.ui.input.key.Key.MediaPause
    // The section open decides first, then whatever is playing.
    val target = when {
        Nav.tab == Tab.PODCASTS && pod.episode != null -> "pod"
        Nav.tab == Tab.MUSIC && music.current != null -> "music"
        Nav.tab == Tab.YOUTUBE && YtSession.item != null -> "yt"
        music.current != null && music.playing -> "music"
        pod.episode != null && pod.playing -> "pod"
        else -> return false
    }
    return when (target) {
        "music" -> when {
            isToggle -> toggle(music.playing) { music.toggle() }
            k == androidx.compose.ui.input.key.Key.MediaNext -> { music.next(); true }
            k == androidx.compose.ui.input.key.Key.MediaPrevious -> { music.previous(); true }
            k == androidx.compose.ui.input.key.Key.MediaFastForward -> { music.seekTo(music.position + 10_000); true }
            k == androidx.compose.ui.input.key.Key.MediaRewind -> { music.seekTo((music.position - 10_000).coerceAtLeast(0)); true }
            else -> false
        }
        "pod" -> when {
            isToggle -> toggle(pod.playing) { pod.toggle() }
            k == androidx.compose.ui.input.key.Key.MediaFastForward || k == androidx.compose.ui.input.key.Key.MediaNext -> { pod.skip(30_000); true }
            k == androidx.compose.ui.input.key.Key.MediaRewind || k == androidx.compose.ui.input.key.Key.MediaPrevious -> { pod.skip(-15_000); true }
            else -> false
        }
        else -> when {
            isToggle -> toggle(YtSession.playing) { YtSession.toggle() }
            k == androidx.compose.ui.input.key.Key.MediaFastForward -> { YtSession.skip(10_000); true }
            k == androidx.compose.ui.input.key.Key.MediaRewind -> { YtSession.skip(-10_000); true }
            else -> false
        }
    }
}
