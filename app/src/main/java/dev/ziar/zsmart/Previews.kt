package dev.ziar.zsmart

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.zip.ZipFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private const val ARCHIVE_LIMIT = 128L * 1024L * 1024L
private const val EXPANDED_LIMIT = 64L * 1024L * 1024L

private enum class PreviewType { Image, Text, Zip }
private val textExtensions = setOf("txt", "md", "log", "csv", "json", "kt", "java", "js", "ts", "xml", "py", "php", "css", "html", "sh", "yaml", "ini")
private fun previewType(entry: Entry): PreviewType? = when {
    entry.folder -> null
    entry.name.substringAfterLast('.', "").lowercase(Locale.ROOT) == "zip" -> PreviewType.Zip
    entry.mime.startsWith("image/") || entry.kind == Kind.Images -> PreviewType.Image
    entry.mime.startsWith("text/") || entry.name.substringAfterLast('.', "").lowercase(Locale.ROOT) in textExtensions -> PreviewType.Text
    else -> null
}

internal fun canPreview(entry: Entry) = previewType(entry) != null

internal fun safeArchiveSegments(path: String): List<String> {
    if (path.startsWith('/') || ':' in path || '\\' in path) throw InvalidName()
    return path.trimEnd('/').split('/').map { segment ->
        if (segment != segment.trim()) throw InvalidName()
        checkedName(segment)
    }
}

private class BoundedStream(source: java.io.InputStream, private var remaining: Long) : java.io.FilterInputStream(source) {
    override fun read(): Int {
        val value = super.read()
        if (value >= 0 && remaining-- == 0L) throw IOException()
        return value
    }

    override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
        val count = super.read(bytes, offset, minOf(length.toLong(), remaining + 1).toInt())
        if (count >= 0) {
            remaining -= count
            if (remaining < 0) throw IOException()
        }
        return count
    }
}

private suspend fun <T> openZip(cacheDir: File, storage: SafStorage, entry: Entry, action: (ZipFile) -> T): T {
    if (entry.bytes > ARCHIVE_LIMIT) throw OperationUnsupported()
    val job = currentCoroutineContext()
    val staged = File.createTempFile("preview-", ".zip", cacheDir)
    try {
        storage.input(entry).use { input ->
            staged.outputStream().use { output ->
                val bytes = ByteArray(64 * 1024)
                val bounded = BoundedStream(input, ARCHIVE_LIMIT)
                while (true) {
                    job.ensureActive()
                    val count = bounded.read(bytes)
                    if (count < 0) break
                    output.write(bytes, 0, count)
                }
            }
        }
        return ZipFile(staged).use(action)
    } finally {
        staged.delete()
    }
}

internal suspend fun extractZipMember(cacheDir: File, storage: SafStorage, archive: Entry, item: String, destination: Entry) {
    val name = safeArchiveSegments(item).last()
    val job = currentCoroutineContext()
    openZip(cacheDir, storage, archive) { zip ->
        val matches = zip.entries().asSequence().filter { it.name == item }.take(2).toList()
        val entry = matches.singleOrNull() ?: throw OperationUnsupported()
        if (entry.isDirectory || entry.size !in 0..EXPANDED_LIMIT) throw OperationUnsupported()
        val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase(Locale.ROOT))
            ?: "application/octet-stream"
        storage.writeVerified(destination, name, mime, {
            BoundedStream(zip.getInputStream(entry), EXPANDED_LIMIT)
        }) { job.ensureActive() }
    }
}

private sealed interface PreviewContent {
    data class Text(val value: String) : PreviewContent
    data class Photo(val bitmap: Bitmap) : PreviewContent
    data class Members(val items: List<String>, val truncated: Boolean) : PreviewContent
    data object Error : PreviewContent
}

private suspend fun preview(cache: File, storage: SafStorage, entry: Entry): PreviewContent = when (previewType(entry)) {
    PreviewType.Image -> {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        storage.input(entry).use { BitmapFactory.decodeStream(it, null, options) }
        if (options.outWidth <= 0 || options.outHeight <= 0) throw IOException()
        val sample = generateSequence(1) { it * 2 }.first { maxOf(options.outWidth, options.outHeight) / it <= 1440 }
        val sized = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = storage.input(entry).use { BitmapFactory.decodeStream(it, null, sized) } ?: throw IOException()
        PreviewContent.Photo(bitmap)
    }
    PreviewType.Text -> {
        val text = storage.input(entry).use { it.readNBytesCompat(64 * 1024) }.toString(Charsets.UTF_8)
        PreviewContent.Text(text)
    }
    PreviewType.Zip -> openZip(cache, storage, entry) { zip ->
        val list = zip.entries().asSequence().filter { !it.isDirectory }.take(151).mapNotNull { member ->
            runCatching { safeArchiveSegments(member.name) }.getOrNull()?.let { member.name }
        }.toList()
        PreviewContent.Members(list.distinct().take(150), zip.size() > 150)
    }
    null -> PreviewContent.Error
}

@Composable
internal fun FilePreview(storage: SafStorage, entry: Entry, cache: File, dismiss: () -> Unit, chooseZipItem: (String) -> Unit) {
    var content by remember(entry.uri) { mutableStateOf<PreviewContent?>(null) }
    LaunchedEffect(entry.uri) {
        content = withContext(Dispatchers.IO) {
            try {
                preview(cache, storage, entry)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                PreviewContent.Error
            }
        }
    }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(entry.name, maxLines = 2) },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                when (val result = content) {
                    null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    is PreviewContent.Photo -> Image(result.bitmap.asImageBitmap(), entry.name,
                        Modifier.fillMaxWidth().heightIn(max = 440.dp), contentScale = ContentScale.Fit)
                    is PreviewContent.Text -> {
                        Text(l(Label.PreviewLimit), style = MaterialTheme.typography.labelSmall)
                        SelectionContainer { Text(result.value, Modifier.padding(top = 8.dp)) }
                    }
                    is PreviewContent.Members -> {
                        if (result.truncated) Text(l(Label.ArchiveLimit), style = MaterialTheme.typography.labelSmall)
                        if (result.items.isEmpty()) EmptyCard()
                        result.items.forEach { member ->
                            TextButton(onClick = { chooseZipItem(member) }) { Text(member) }
                        }
                    }
                    PreviewContent.Error -> Text(l(Label.Error))
                }
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text(l(Label.Back)) } }
    )
}
