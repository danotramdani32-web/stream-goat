package com.lagradost.cloudstream3.linux.ui

import com.lagradost.cloudstream3.linux.Lyrics
import com.lagradost.cloudstream3.linux.Music
import com.lagradost.cloudstream3.linux.MusicLibrary
import com.lagradost.cloudstream3.linux.Settings
import com.lagradost.cloudstream3.linux.yt.Yt
import javafx.animation.Animation
import javafx.animation.Interpolator
import javafx.animation.RotateTransition
import javafx.geometry.Pos
import javafx.scene.CacheHint
import javafx.scene.Node
import javafx.scene.control.ProgressIndicator
import javafx.scene.image.ImageView
import javafx.scene.layout.HBox
import javafx.scene.layout.Priority
import javafx.scene.layout.Region
import javafx.scene.layout.StackPane
import javafx.scene.layout.VBox
import javafx.scene.paint.Color
import javafx.scene.paint.CycleMethod
import javafx.scene.paint.LinearGradient
import javafx.scene.paint.Stop
import javafx.scene.shape.Circle
import javafx.util.Duration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * The full-screen player, as on Android tablets and TVs: the cover as a spinning record on the left; the title, actions,
 * timeline and controls on the right, with Lyrics · Up next · Info under them. The corner button shows the lyrics alone, big.
 */
class MusicPlayer : StackPane(), OwnBack {
    private val heading = label("NOW PLAYING", "music-over")
    private val smallPlay = round(Icons.PAUSE, "Play or pause") { Music.toggle() }
    private val words = round(Icons.FULLSCREEN, "Lyrics alone") { showLyrics(!lyricsOnly) }
    private val body = StackPane().apply { VBox.setVgrow(this, Priority.ALWAYS); minHeight = 0.0 }
    private var lyricsOnly = false
    private val whole by lazy { WholePlayer() }

    init {
        styleClass += "music-player"
        // Black stays black on AMOLED screens.
        if (Theme.mode == ThemeMode.AMOLED) styleClass += "plain"
        val bar = hbox(14.0, round(Icons.CHEVRON_DOWN, "Close (Esc)") { ownBack() || Nav.window.closeCover() }, heading, spacer(), smallPlay, words)
        children += VBox(10.0, bar, body).pad(16.0, 40.0, 0.0, 40.0)
        musicKeys(this)
        followMusic(this) {
            // Nothing playing any more: the player closes.
            if (Music.current == null) javafx.application.Platform.runLater { if (scene != null && Music.current == null) Nav.window.closeCover() }
            smallPlay.children.setAll(icon(if (Music.playing) Icons.PAUSE else Icons.PLAY, 20.0))
        }
        showLyrics(false)
    }

    private fun round(path: String, name: String, action: () -> Unit) = StackPane(icon(path, 20.0)).apply { styleClass += "nav-round"; tooltip(name); onClick { action() } }

    internal fun showLyrics(on: Boolean) {
        lyricsOnly = on
        heading.text = if (on) "LYRICS" else "NOW PLAYING"
        smallPlay.isVisible = on
        words.children.setAll(icon(if (on) Icons.FULLSCREEN_EXIT else Icons.FULLSCREEN, 20.0))
        words.styleClass.remove("active"); if (on) words.styleClass += "active"
        body.children.setAll(if (on) LyricsView(big = true) else whole)
    }

    override fun ownBack(): Boolean { if (!lyricsOnly) return false; showLyrics(false); return true }

    companion object {
        fun open() { if (Music.current != null) Nav.window.showCover(MusicPlayer()) }

        /** The song's video, in the YouTube tab's player (the music pauses: one thing at a time). */
        fun video(t: Music.Track) {
            val id = Music.videoId(t) ?: run { Toasts.show("Play this song first, then open its video"); return }
            Music.pauseForVideo()
            Nav.window.closeCover()
            Nav.window.watchYt(Yt.videoItem(id, t.title, t.artist, t.thumbnail, t.seconds * 1000))
        }
    }
}

private class WholePlayer : HBox(24.0) {
    private val record = SpinningRecord()
    private val title = label("", "music-title").apply { isWrapText = true; maxHeight = 92.0 }
    private val by = label("", "music-by")
    private val actions = HBox(8.0)
    private val seek = SeekBar { Music.seekTo(it) }.apply { styleClass += "music-seek" }
    private val at = label("", "yt-time")
    private val end = label("", "yt-time")
    private val play = StackPane().apply { styleClass += "music-play"; setMinSize(64.0, 64.0); setMaxSize(64.0, 64.0); tooltip("Play or pause (Space)"); onClick { Music.toggle() } }
    private val volume = YtVolume(muted = { Music.muted }, change = Music::changeVolume, toggle = Music::toggleMute)
    private var tab = "lyrics"
    private val tabs = HBox(6.0)
    private val page = StackPane().apply { VBox.setVgrow(this, Priority.ALWAYS); minHeight = 0.0 }
    private var shown: String? = null

    init {
        val left = StackPane(record).apply { minWidth = 0.0; minHeight = 0.0 }
        val right = VBox(6.0, label("PLAYING FROM YOUTUBE", "music-over", "accent-text"), title, by,
            chipLine(actions).also { VBox.setMargin(it, javafx.geometry.Insets(8.0, 0.0, 6.0, 0.0)) },
            seek, hbox(8.0, at, spacer(), end),
            hbox(18.0, control(Icons.SKIP_PREVIOUS, "Previous (P)") { Music.previous() }, play, control(Icons.SKIP_NEXT, "Next (N)") { Music.next() }, spacer(), volume),
            tabs, Region().apply { styleClass += "popover-separator" }, page).apply { minWidth = 0.0; minHeight = 0.0 }
        children.addAll(left, right)
        // 42 % for the record, the rest for the song.
        widthProperty().addListener { _, _, w -> val x = (w.toDouble() - 24) * 0.42; left.minWidth = x; left.prefWidth = x; left.maxWidth = x }
        setHgrow(right, Priority.ALWAYS)
        followMusic(this) { update() }
        followMusic(seek, ticks = true) { tick() }
        drawTabs()
    }

    private fun control(path: String, name: String, action: () -> Unit) = button(null, path, "yt-icon-button") { action() }.apply { graphic = icon(path, 28.0); tooltip(name) }

    private fun action(path: String, name: String, on: Boolean = false, run: () -> Unit) = label(name, "music-action").apply {
        graphic = icon(path, 15.0); graphicTextGap = 7.0; minWidth = Region.USE_PREF_SIZE; if (on) styleClass += "on"; onClick { run() }
    }

    private fun update() {
        val t = Music.current ?: return
        record.art(t.thumbnail)
        title.text = t.title
        by.text = Music.error ?: if (Music.loading) "Loading…" else t.artist
        by.styleClass.remove("error-text"); if (Music.error != null) by.styleClass += "error-text"
        play.children.setAll(if (Music.loading) ProgressIndicator().apply { setMaxSize(28.0, 28.0) } else icon(if (Music.playing) Icons.PAUSE else Icons.PLAY, 32.0))
        val liked = MusicLibrary.isFavourite(t)
        keepFocus(actions) { actions.children.setAll(
            action(if (liked) Icons.FAVORITE else Icons.FAVORITE_OUTLINE, "Like", liked) { MusicLibrary.toggleFavourite(t) },
            action(Icons.PLAYLIST_ADD, "Playlist") { SaveToPlaylist.open(t) },
            action(Icons.RADIO, "Radio") { Music.startMix(t) },
            action(Icons.SHUFFLE, "Shuffle", Music.shuffle) { Music.changeShuffle(!Music.shuffle) },
            action(if (Music.repeat == 2) Icons.REPEAT_ONE else Icons.REPEAT, if (Music.repeat == 2) "Repeat this song" else "Repeat", Music.repeat > 0) { Music.changeRepeat((Music.repeat + 1) % 3) },
            action(Icons.VIDEOCAM, "Music video") { MusicPlayer.video(t) }) }
        volume.update()
        if (shown != t.url) { shown = t.url; if (tab == "info") drawPage() }
        tick()
    }

    private fun tick() {
        if (!seek.dragging) seek.set(Music.position, Music.length)
        at.text = ytTime(Music.position); end.text = ytTime(Music.length)
    }

    private fun drawTabs(): Unit = keepFocus(tabs) {
        tabs.children.setAll(listOf("lyrics" to "LYRICS", "next" to "UP NEXT", "info" to "INFO").map { (id, name) ->
            label(name, "music-tab").apply { if (id == tab) styleClass += "active"; onClick { tab = id; drawTabs() } } })
        drawPage()
    }

    private fun drawPage(): Unit { page.children.setAll(when (tab) { "next" -> NextSongs(); "info" -> info(); else -> LyricsView(big = false) }) }

    private fun info(): Node {
        val t = Music.current ?: return Region()
        val rows = listOfNotNull("Title" to t.title, "Artist" to t.artist.ifBlank { "Unknown" }, (Music.length.takeIf { it > 0 } ?: (t.seconds * 1000)).takeIf { it > 0 }?.let { "Length" to ytTime(it) },
            "Plays from" to "YouTube", "Up next" to songCount(Music.upNext.size))
        return pageScroll(VBox(12.0, *rows.map { (k, v) -> HBox(label(k, "muted").apply { minWidth = 120.0 }, label(v).apply { isWrapText = true }) }.toTypedArray()).pad(14.0, 4.0))
    }
}

/**
 * The cover as a vinyl record: the cover is the record's label, with grooves and a shine around it. It turns while the
 * song plays (once every 8 s) and stops where it is when paused.
 */
private class SpinningRecord : Region() {
    private val disc = Circle().apply { styleClass += "music-disc" }
    private val grooves = List(15) { k -> Circle().apply { styleClass += if (k % 3 == 0) "music-groove" else "music-groove-fine" } }
    private val shine = Circle().apply { fill = LinearGradient(0.0, 0.0, 1.0, 1.0, true, CycleMethod.NO_CYCLE,
        *listOf(0.0 to 0.0, 0.30 to 0.0, 0.42 to 0.10, 0.5 to 0.02, 0.58 to 0.09, 0.70 to 0.0, 1.0 to 0.0).map { (at, a) -> Stop(at, Color.color(1.0, 1.0, 1.0, a)) }.toTypedArray()) }
    private val art = ImageView()
    private val label = StackPane(art)
    private val rim = Circle().apply { styleClass += "music-disc-rim" }
    private val hole = Circle().apply { styleClass += "music-hole" }
    // Turned as a picture on the graphics card: nothing is drawn again while it spins.
    private val turning = object : Region() { init { children.addAll(listOf(disc) + grooves + listOf(shine, label, rim, hole)) } }.apply { isCache = true; cacheHint = CacheHint.ROTATE }
    private val spin = RotateTransition(Duration.seconds(8.0), turning).apply { byAngle = 360.0; interpolator = Interpolator.LINEAR; cycleCount = Animation.INDEFINITE }
    private var url: String? = null

    init {
        styleClass += "music-record"
        children += turning
        turning.isManaged = false
        followMusic(this) { if (Music.playing && !Settings.batterySaver) spin.play() else spin.pause() }
        sceneProperty().addListener { _, _, s -> if (s == null) spin.pause() }
    }

    fun art(url: String?) { this.url = url; if (width > 0) load() }
    private var loaded: String? = null
    private fun load() {
        val d = side() * 0.56
        val key = "$url@${d.toInt()}"
        if (key == loaded) return
        loaded = key
        Images.load(art, url?.let(::webAddress), d, d, bias = 0.5)
    }

    private fun side() = minOf(width * 0.86, height * 0.94, 520.0).coerceAtLeast(60.0)

    override fun layoutChildren() {
        val s = side(); val r = s / 2
        turning.resizeRelocate((width - s) / 2, (height - s) / 2, s, s)
        fun Circle.at(radius: Double) { centerX = r; centerY = r; this.radius = radius }
        disc.at(r); shine.at(r)
        grooves.forEachIndexed { k, c -> c.at(r * (0.6 + k * 0.026)) }
        val d = s * 0.56
        label.resizeRelocate(r - d / 2, r - d / 2, d, d)
        label.clip = Circle(d / 2, d / 2, d / 2)
        rim.at(d / 2); hole.at(7.0)
        load()
    }
}

/** What plays after this song, then similar songs (YouTube Music's suggestions). */
private class NextSongs : StackPane() {
    private val rows = VBox(2.0)
    private var drawn: Any? = null
    init {
        children += pageScroll(rows.pad(6.0, 8.0, 24.0, 0.0))
        followMusic(this) {
            val next = Music.upNext.take(50)
            val similar = Music.suggestions.filter { s -> s.url != Music.current?.url && next.none { it.url == s.url } }.take(30)
            val now = next to similar
            if (now != drawn) {
                drawn = now
                rows.children.setAll(next.map { SongRow(it, Music.queue) } + (if (similar.isEmpty()) emptyList() else
                    listOf<Node>(label("Similar songs", "h3").apply { pad(14.0, 4.0, 6.0, 4.0) }) + similar.map { t -> SongRow(t, listOf(t) + similar.filter { it.url != t.url }) }))
                if (rows.children.isEmpty()) rows.children += label("Nothing after this song yet.", "muted").apply { pad(12.0, 4.0) }
            }
        }
    }
}

/**
 * Synced lyrics: the line being sung fills with the accent as it's sung and stays in view; a click on a line goes there.
 * [big]: the lyrics alone (large lines, the sung one about a third down); otherwise a few lines under the controls.
 */
internal class LyricsView(private val big: Boolean) : StackPane() {
    private val lines = VBox(if (big) 14.0 else 8.0)
    private val scroll = pageScroll(lines)
    private var url: String? = null
    private var list: List<Lyrics.Line> = emptyList()
    private var now = -2
    /** Scrolled by hand: it stays there for a few seconds. */
    private var heldUntil = 0L

    init {
        styleClass += if (big) "music-lyrics-big" else "music-lyrics"
        lines.pad(12.0, 10.0, if (big) 400.0 else 160.0, 0.0)
        children += scroll
        scroll.addEventFilter(javafx.scene.input.ScrollEvent.SCROLL) { heldUntil = System.currentTimeMillis() + 5_000 }
        followMusic(this) { Music.current?.let { if (it.url != url) load(it) } }
        followMusic(lines, ticks = true) { sing() }
        // The page got its size: the sung line is where it belongs from the start.
        heightProperty().addListener { _, _, _ -> javafx.application.Platform.runLater { follow(false) } }
    }

    private fun load(t: Music.Track) {
        url = t.url
        Lyrics.cached(t.url)?.let { show(it); return }
        children.setAll(ProgressIndicator().apply { setMaxSize(34.0, 34.0) })
        ui.launch {
            val found = runCatching { Lyrics.find(t) }.onFailure { if (it is CancellationException) throw it }.getOrDefault(emptyList())
            if (url == t.url) show(found)
        }
    }

    private fun show(found: List<Lyrics.Line>) {
        list = found; now = -2
        if (found.isEmpty()) { children.setAll(label("No synced lyrics found for this song", "muted")); return }
        lines.children.setAll(found.map { l -> label(l.text.ifBlank { "♪" }, "music-line").apply { isWrapText = true; maxWidth = Double.MAX_VALUE; minHeight = Region.USE_PREF_SIZE; onClick { heldUntil = 0; Music.seekTo(l.ms) } } })
        children.setAll(scroll)
        sing()
        javafx.application.Platform.runLater { follow(false) }
    }

    private fun sing() {
        if (list.isEmpty() || lines.children.size != list.size) return
        val i = list.indexOfLast { it.ms <= Music.position }
        if (i != now) {
            val before = now
            now = i
            // Only the lines that change: the ones between the old and the new sung line.
            val range = if (before == -2) list.indices else (minOf(before, i).coerceAtLeast(0)..maxOf(before, i).coerceAtMost(list.lastIndex))
            for (k in range) lines.children[k].let { l ->
                l.style = ""
                l.styleClass.removeAll("sung", "past")
                if (k == i) l.styleClass += "sung" else if (k < i) l.styleClass += "past"
            }
            follow(before != -2)
        }
        val line = list.getOrNull(i) ?: return
        // How much of this line has been sung, from its start to the next line's.
        val end = list.getOrNull(i + 1)?.ms ?: (line.ms + 4000)
        val f = ((Music.position - line.ms).toDouble() / (end - line.ms).coerceAtLeast(1)).coerceIn(0.0, 1.0)
        val rest = if (Theme.isLight) "rgba(16,16,20,0.6)" else "rgba(255,255,255,0.7)"
        val part = "%.1f".format(java.util.Locale.ROOT, f * 100)
        // An inline style: a colour set in code loses to the theme's own.
        lines.children[i].style = "-fx-text-fill: linear-gradient(to right, -cs-accent $part%, $rest $part%);"
    }

    private fun follow(smoothly: Boolean) {
        val l = lines.children.getOrNull(now.coerceAtLeast(0)) ?: return
        if (now < 0 || System.currentTimeMillis() < heldUntil || lines.height <= scroll.viewportBounds.height) return
        val y = l.boundsInParent.minY - if (big) scroll.viewportBounds.height * 0.32 else 34.0
        val to = (y / (lines.height - scroll.viewportBounds.height)).coerceIn(0.0, 1.0)
        if (smoothly) animate(scroll.vvalueProperty(), to, 380.0) else scroll.vvalue = to
    }
}

/** The song carrying on while you use the rest of the app: its pill at the bottom right (X stops the music). */
class MusicMini : StackPane() {
    private var on = false
    /** Paused from here or by itself it stays; a video that took over the sound puts it away. */
    private var playedHere = false

    init {
        isPickOnBounds = false
        maxWidth = USE_PREF_SIZE; maxHeight = USE_PREF_SIZE
        children += MusicPill(close = true)
        isVisible = false; isManaged = false
        Music.watch(::update)
        YtSession.others += { playedHere = false; update() }
    }

    /** [on]: another page than Music is showing. */
    fun show(on: Boolean) { this.on = on; if (!on) playedHere = false; update() }

    private fun update() {
        if (Music.playing) playedHere = true
        val now = on && Music.current != null && playedHere
        if (now != isVisible) { isVisible = now; isManaged = now }
    }
}
