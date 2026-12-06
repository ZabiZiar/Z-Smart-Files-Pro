package dev.ziar.zsmart

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.os.Build
import android.os.CancellationSignal
import android.util.LruCache
import android.util.Size
import android.widget.FrameLayout
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as ComposeSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

internal class AudioDesk(private val context: Context) {
    private val manager = context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(attributes).setOnAudioFocusChangeListener {
            if (it < 0) pause()
        }.build()
    private var player: MediaPlayer? = null
    private var queue: List<Entry> = emptyList()
    private var cursor = 0
    private var foreground = true
    var track by mutableStateOf<Entry?>(null)
        private set
    var playing by mutableStateOf(false)
        private set
    var loading by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set
    var position by mutableIntStateOf(0)
        private set
    var duration by mutableIntStateOf(0)
        private set

    fun play(entry: Entry, tracks: List<Entry>) {
        val oldIndex = tracks.indexOfFirst { it.uri == entry.uri }
        queue = if (oldIndex >= 0) tracks else listOf(entry)
        cursor = oldIndex.coerceAtLeast(0)
        start(entry)
    }

    private fun start(entry: Entry) {
        releasePlayer()
        track = entry
        duration = 0
        position = 0
        loading = true
        failed = false
        val next = MediaPlayer()
        player = next
        try {
            next.setAudioAttributes(attributes)
            next.setDataSource(context, entry.uri)
            next.setOnPreparedListener {
                if (player == it) {
                    duration = it.duration.coerceAtLeast(0)
                    loading = false
                    resume()
                }
            }
            next.setOnCompletionListener {
                if (player == it) {
                    playing = false
                    if (cursor < queue.lastIndex) skip(1)
                    else {
                        position = duration
                        manager.abandonAudioFocusRequest(focus)
                    }
                }
            }
            next.setOnErrorListener { failedPlayer, _, _ ->
                if (player == failedPlayer) fail()
                true
            }
            next.prepareAsync()
        } catch (_: Exception) {
            fail()
        }
    }

    private fun fail() {
        releasePlayer()
        loading = false
        failed = true
    }

    private fun resume() {
        if (loading || failed || !foreground) return
        val current = player ?: return
        if (manager.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return
        if (position >= duration && duration > 0) current.seekTo(0)
        try {
            current.start()
            playing = true
        } catch (_: IllegalStateException) {
            fail()
        }
    }

    fun setForeground(active: Boolean) {
        foreground = active
        if (!active) pause()
    }

    fun pause() {
        if (playing) {
            runCatching { player?.pause() }
            playing = false
            updatePosition()
            manager.abandonAudioFocusRequest(focus)
        }
    }

    fun toggle() {
        if (playing) pause()
        else if (failed) track?.let(::start)
        else resume()
    }

    fun seek(milliseconds: Int) {
        if (loading || failed || duration <= 0) return
        val target = milliseconds.coerceIn(0, duration)
        if (runCatching { player?.seekTo(target) }.isSuccess) position = target
    }

    fun canSkip(step: Int) = cursor + step in queue.indices

    fun skip(step: Int) {
        if (canSkip(step)) {
            cursor += step
            start(queue[cursor])
        }
    }

    fun updatePosition() {
        if (!loading && !failed) position = runCatching { player?.currentPosition ?: 0 }.getOrDefault(position)
    }

    fun stop() {
        releasePlayer()
        track = null
        queue = emptyList()
        loading = false
        failed = false
    }

    private fun releasePlayer() {
        player?.release()
        player = null
        playing = false
        manager.abandonAudioFocusRequest(focus)
    }
}

private val smallMedia = object : LruCache<String, Bitmap>(10 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
}

private fun decodePhoto(context: Context, entry: Entry, limit: Int): Bitmap? {
    val resolver = context.contentResolver
    val opt = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(entry.uri)?.use { BitmapFactory.decodeStream(it, null, opt) }
    if (opt.outWidth < 1 || opt.outHeight < 1) return null
    var scale = 1
    while (max(opt.outWidth, opt.outHeight) / scale > limit) scale *= 2
    val decoded = BitmapFactory.Options().apply { inSampleSize = scale }
    return resolver.openInputStream(entry.uri)?.use { BitmapFactory.decodeStream(it, null, decoded) }
}

private val thumbnailDispatcher = Dispatchers.IO.limitedParallelism(2)

internal suspend fun fileThumbnail(context: Context, entry: Entry): Bitmap? = withContext(thumbnailDispatcher) {
    val key = "${entry.uri}:${entry.modified}:${entry.bytes}"
    smallMedia.get(key)?.let { return@withContext it }
    val bitmap = try {
        when (entry.kind) {
            Kind.Images -> {
                val thumb = if (Build.VERSION.SDK_INT >= 29) runCatching {
                    context.contentResolver.loadThumbnail(entry.uri, Size(320, 320), CancellationSignal())
                }.getOrNull() else null
                thumb ?: decodePhoto(context, entry, 320)
            }
            Kind.Videos -> if (Build.VERSION.SDK_INT >= 29) runCatching {
                context.contentResolver.loadThumbnail(entry.uri, Size(320, 320), null)
            }.getOrNull() ?: videoThumbnail(context, entry) else videoThumbnail(context, entry)
            Kind.Audio -> MediaMetadataRetriever().let { retriever ->
                try {
                    retriever.setDataSource(context, entry.uri)
                    val cover = retriever.embeddedPicture
                    if (cover == null || cover.size > 8_000_000) null else {
                        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(cover, 0, cover.size, opts)
                        var sample = 1
                        while (max(opts.outWidth, opts.outHeight) / sample > 256) sample *= 2
                        BitmapFactory.decodeByteArray(cover, 0, cover.size, BitmapFactory.Options().apply { inSampleSize = sample })
                    }
                } finally {
                    retriever.release()
                }
            }
            else -> null
        }
    } catch (_: Exception) { null }
    if (bitmap != null) smallMedia.put(key, bitmap)
    bitmap
}

private fun videoThumbnail(context: Context, entry: Entry): Bitmap? {
    if (Build.VERSION.SDK_INT < 27) return null
    val player = MediaMetadataRetriever()
    return try {
        player.setDataSource(context, entry.uri)
        player.getScaledFrameAtTime(-1, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 320, 180)
    } finally {
        player.release()
    }
}

@Composable
internal fun MediaTile(entry: Entry, modifier: Modifier, scale: ContentScale = ContentScale.Crop) {
    val context = LocalContext.current
    var bitmap by remember(entry.uri, entry.modified, entry.bytes) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(entry.uri, entry.modified, entry.bytes) { bitmap = fileThumbnail(context, entry) }
    Box(modifier.background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
        val thumbnail = bitmap
        if (thumbnail != null) Image(thumbnail.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = scale)
        else FileMark(categoryLabel(entry.kind), Modifier.size(30.dp), MaterialTheme.colorScheme.onSecondaryContainer)
    }
}

@OptIn(ExperimentalFoundationApi::class)
internal fun LazyListScope.mediaGallery(rows: List<Indexed>, select: (Entry) -> Unit, more: (Indexed) -> Unit) {
    if (rows.isEmpty()) item { EmptyCard(l(Label.NoCategoryFiles)) }
    items((rows.size + 1) / 2, key = { rows[it * 2].entry.uri.toString() }) { i ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (index in (i * 2) until minOf(i * 2 + 2, rows.size)) {
                val row = rows[index]
                Card(modifier = Modifier.weight(1f).combinedClickable(onClick = { select(row.entry) }, onLongClick = { more(row) }),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Box {
                        MediaTile(row.entry, Modifier.fillMaxWidth().aspectRatio(1.28f))
                        if (row.entry.kind == Kind.Videos) Surface(
                            modifier = Modifier.align(Alignment.Center), shape = RoundedCornerShape(20.dp),
                            color = Color(0xCC122142), contentColor = Color.White
                        ) {
                            Icon(Icons.Default.PlayArrow, null, Modifier.padding(7.dp))
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(row.entry.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelLarge)
                        IconButton(onClick = { more(row) }, modifier = Modifier.size(44.dp)) {
                            Icon(Icons.Default.MoreVert, l(Label.Properties))
                        }
                    }
                }
            }
            if (i * 2 + 1 == rows.size) Spacer(Modifier.weight(1f))
        }
    }
}

internal fun LazyListScope.musicRows(rows: List<Indexed>, desk: AudioDesk, select: (Entry) -> Unit, more: (Indexed) -> Unit) {
    if (rows.isEmpty()) item { EmptyCard(l(Label.NoCategoryFiles)) }
    items(rows.size, key = { rows[it].entry.uri.toString() }) { i ->
        val row = rows[i]
        val context = LocalContext.current
        val current = desk.track?.uri == row.entry.uri
        Surface(onClick = { select(row.entry) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
            color = if (current) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface) {
            Row(Modifier.padding(start = 10.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = RoundedCornerShape(12.dp)) { MediaTile(row.entry, Modifier.size(54.dp)) }
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(row.entry.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                    Text(bytes(context, row.entry.bytes), style = MaterialTheme.typography.bodySmall)
                }
                IconButton(onClick = { more(row) }) { Icon(Icons.Default.MoreVert, l(Label.Properties)) }
            }
        }
    }
}

@Composable
private fun AudioIcon(playing: Boolean, description: String, tint: Color) {
    if (!playing) Icon(Icons.Default.PlayArrow, description)
    else Canvas(Modifier.size(24.dp)) {
        drawRoundRect(tint, Offset(size.width * .23f, size.height * .18f),
            ComposeSize(size.width * .18f, size.height * .64f))
        drawRoundRect(tint, Offset(size.width * .59f, size.height * .18f),
            ComposeSize(size.width * .18f, size.height * .64f))
    }
}

@Composable
internal fun AudioDock(desk: AudioDesk) {
    val track = desk.track ?: return
    var expanded by remember { mutableStateOf(false) }
    LaunchedEffect(desk.playing) {
        while (desk.playing) {
            desk.updatePosition()
            delay(350)
        }
    }
    Surface(Modifier.fillMaxWidth().padding(horizontal = 12.dp), shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.secondaryContainer, tonalElevation = 5.dp) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = RoundedCornerShape(12.dp)) { MediaTile(track, Modifier.size(44.dp)) }
                Column(Modifier.weight(1f).clickable { expanded = !expanded }.padding(horizontal = 8.dp)) {
                    Text(track.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                    Text(when {
                        desk.failed -> l(Label.PlaybackError)
                        desk.loading -> l(Label.Busy)
                        else -> timeLabel(desk.position) + " / " + timeLabel(desk.duration)
                    }, maxLines = 1, style = MaterialTheme.typography.labelSmall)
                }
                val action = if (desk.playing) l(Label.PauseAudio) else l(Label.PlayAudio)
                FilledIconButton(onClick = desk::toggle, enabled = !desk.loading, modifier = Modifier.size(44.dp)
                    .then(Modifier.audioDescription(action))) { AudioIcon(desk.playing, action, LocalContentColor.current) }
                IconButton(onClick = desk::stop, modifier = Modifier.size(44.dp)) { Icon(Icons.Default.Close, l(Label.Cancel)) }
            }
            if (expanded) {
                Slider(value = desk.position.toFloat().coerceIn(0f, desk.duration.coerceAtLeast(1).toFloat()),
                    onValueChange = { desk.seek(it.toInt()) }, valueRange = 0f..desk.duration.coerceAtLeast(1).toFloat(),
                    enabled = !desk.loading && !desk.failed, modifier = Modifier.audioDescription(l(Label.SeekAudio)))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { desk.skip(-1) }, enabled = desk.canSkip(-1)) { Text(l(Label.PreviousTrack)) }
                    TextButton(onClick = { desk.skip(1) }, enabled = desk.canSkip(1)) { Text(l(Label.NextTrack)) }
                }
            }
        }
    }
}

private fun timeLabel(milliseconds: Int): String {
    val seconds = milliseconds / 1000
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}

private fun Modifier.audioDescription(description: String): Modifier =
    this.semantics { contentDescription = description }

@Composable
internal fun MediaViewer(playlist: List<Entry>, selected: Entry, dismiss: () -> Unit) {
    var current by remember(selected.uri) { mutableIntStateOf(playlist.indexOfFirst { it.uri == selected.uri }.coerceAtLeast(0)) }
    val entry = playlist.getOrNull(current) ?: selected
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = Color(0xFF0A1122), contentColor = Color.White) {
            Column(Modifier.fillMaxSize().systemBarsPadding().padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = dismiss) { Icon(Icons.Default.Close, l(Label.Back)) }
                    Text(entry.name, Modifier.weight(1f).padding(horizontal = 8.dp), maxLines = 2,
                        overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                    if (playlist.size > 1) Text("${current + 1} / ${playlist.size}", style = MaterialTheme.typography.labelMedium)
                }
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    key(entry.uri) {
                        if (entry.kind == Kind.Videos) EmbeddedVideo(entry)
                        else FullPhoto(entry)
                    }
                }
                if (playlist.size > 1) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { current-- }, enabled = current > 0) { Text(l(Label.PreviousTrack)) }
                    TextButton(onClick = { current++ }, enabled = current < playlist.lastIndex) { Text(l(Label.NextTrack)) }
                }
            }
        }
    }
}

@Composable
private fun FullPhoto(entry: Entry) {
    val context = LocalContext.current
    var loaded by remember { mutableStateOf(false) }
    var photo by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(entry.uri) {
        photo = withContext(Dispatchers.IO) {
            runCatching {
                if (Build.VERSION.SDK_INT >= 28) {
                    val source = android.graphics.ImageDecoder.createSource(context.contentResolver, entry.uri)
                    android.graphics.ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                        val edge = max(info.size.width, info.size.height)
                        if (edge > 1920) decoder.setTargetSampleSize((edge + 1919) / 1920)
                    }
                } else decodePhoto(context, entry, 1920)
            }.getOrNull()
        }
        loaded = true
    }
    val image = photo
    if (image != null) {
        var scale by remember { mutableFloatStateOf(1f) }
        var pan by remember { mutableStateOf(Offset.Zero) }
        val transform = rememberTransformableState { zoomChange, panChange, _ ->
            scale = (scale * zoomChange).coerceIn(1f, 5f)
            pan = if (scale == 1f) Offset.Zero else pan + panChange
        }
        BoxWithConstraints(Modifier.fillMaxSize().transformable(transform), contentAlignment = Alignment.Center) {
            val limitX = constraints.maxWidth * (scale - 1f) / 2
            val limitY = constraints.maxHeight * (scale - 1f) / 2
            Image(image.asImageBitmap(), entry.name, Modifier.fillMaxSize().graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = pan.x.coerceIn(-limitX, limitX)
                translationY = pan.y.coerceIn(-limitY, limitY)
            }, contentScale = ContentScale.Fit)
        }
    } else if (loaded) Text(l(Label.PlaybackError))
    else CircularProgressIndicator()
}

@Composable
private fun EmbeddedVideo(entry: Entry) {
    var failed by remember { mutableStateOf(false) }
    AndroidView(modifier = Modifier.fillMaxSize(), factory = { context ->
        FrameLayout(context).apply {
            val video = VideoView(context)
            val controls = MediaController(context)
            video.setMediaController(controls)
            video.setOnPreparedListener { video.start(); controls.show(3000) }
            video.setOnErrorListener { _, _, _ -> failed = true; true }
            addView(video, FrameLayout.LayoutParams(-1, -1, android.view.Gravity.CENTER))
            video.setVideoURI(entry.uri)
        }
    }, onRelease = { layout -> (layout.getChildAt(0) as? VideoView)?.stopPlayback() })
    if (failed) Text(l(Label.PlaybackError))
}
