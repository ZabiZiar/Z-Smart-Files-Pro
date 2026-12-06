package dev.ziar.zsmart

import android.content.Context
import android.text.format.Formatter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

internal fun bytes(context: Context, size: Long): String =
    if (size < 0) Label.Unknown.text(currentLocale(context)) else Formatter.formatFileSize(context, size)

private fun currentLocale(context: Context): String =
    context.getSharedPreferences("library", Context.MODE_PRIVATE).getString("language", "en") ?: "en"

@Composable
internal fun Heading(title: String) {
    Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
}

@Composable
internal fun EmptyCard(message: String = l(Label.Empty)) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Text(message, Modifier.fillMaxWidth().padding(16.dp), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun ActionCard(title: String, description: String?, action: () -> Unit) {
    Card(onClick = action, modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (description != null) Text(description, style = MaterialTheme.typography.bodySmall)
            }
            Text("›", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.headlineSmall)
        }
    }
}

@Composable
private fun Gauge(fraction: Float, tint: Color, track: Color, modifier: Modifier) {
    Canvas(modifier) {
        val stroke = 8.dp.toPx()
        val offset = Offset(stroke / 2, stroke / 2)
        val diameter = Size(size.width - stroke, size.height - stroke)
        drawArc(track, -90f, 360f, false, offset, diameter, style = Stroke(stroke))
        if (fraction > 0f) drawArc(tint, -90f, 360f * fraction, false, offset, diameter, style = Stroke(stroke, cap = StrokeCap.Round))
    }
}

@Composable
internal fun StorageBanner(volumes: List<Volume>) {
    val context = LocalContext.current
    var active by remember { mutableIntStateOf(0) }
    val volume = volumes.getOrNull(active) ?: volumes.firstOrNull()
    val used = volume?.let { (it.total - it.available).coerceAtLeast(0L) } ?: 0L
    val ratio = (used.toFloat() / (volume?.total ?: 1L).coerceAtLeast(1L)).coerceIn(0f, 1f)
    val textColor = Color(0xFFEEFFF6)
    Box(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF102D2A), Color(0xFF234D40))), RoundedCornerShape(28.dp))) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(l(Label.Storage), color = Color(0xFFB3E6D0), style = MaterialTheme.typography.labelLarge)
            if (volume != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(bytes(context, volume.available), color = textColor, style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold)
                        Text(l(Label.Free), color = Color(0xFFB3E6D0), style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(8.dp))
                        Text(l(Label.Capacity) + " · " + bytes(context, volume.total), color = textColor)
                        Text(l(Label.Used) + " · " + bytes(context, used), color = textColor)
                    }
                    Box(Modifier.size(84.dp), contentAlignment = Alignment.Center) {
                        Gauge(ratio, Color(0xFF6EF0B9), Color(0xFF53746A), Modifier.fillMaxSize())
                        Text("${(ratio * 100).toInt()}%", color = textColor, fontWeight = FontWeight.SemiBold)
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    volumes.forEachIndexed { i, item ->
                        FilterChip(i == active, { active = i }, label = { Text(item.name, color = textColor) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFF477965)))
                    }
                }
            } else Text(l(Label.Unknown), color = textColor)
        }
    }
}

private val categories = listOf(Label.Images, Label.Videos, Label.Audio, Label.Documents, Label.Downloads,
    Label.Installers, Label.Archives, Label.Projects, Label.Other)
private val glyphs = listOf("▧", "▷", "♫", "▤", "↓", "◇", "▣", "⌘", "⋯")
private val tokenColors = listOf(Color(0xFFB9EED9), Color(0xFFD9E5FF), Color(0xFFF3D8E8), Color(0xFFF9E4B8))

@Composable
internal fun CategoryGrid(open: (Label) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        categories.chunked(3).forEachIndexed { rowIndex, labels ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                labels.forEachIndexed { columnIndex, label ->
                    val i = rowIndex * 3 + columnIndex
                    Card(onClick = { open(label) }, modifier = Modifier.weight(1f),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(Modifier.size(36.dp).background(tokenColors[i % tokenColors.size], RoundedCornerShape(11.dp)),
                                contentAlignment = Alignment.Center) {
                                Text(glyphs[i], style = MaterialTheme.typography.titleMedium, color = Color(0xFF18332C))
                            }
                            Text(l(label), style = MaterialTheme.typography.labelMedium, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun EntryCard(entry: Entry, note: String?, selected: Boolean, open: () -> Unit, menu: () -> Unit, compact: Boolean = false) {
    val context = LocalContext.current
    Surface(modifier = Modifier.fillMaxWidth().combinedClickable(onClick = open, onLongClick = menu),
        shape = RoundedCornerShape(16.dp), color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface) {
        Row(Modifier.padding(start = 10.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!compact) {
                Box(Modifier.size(40.dp).background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center) {
                    Text(if (entry.folder) "▰" else glyphs[categories.indexOf(Label.valueOf(entry.kind.name))],
                        color = MaterialTheme.colorScheme.onSecondaryContainer, style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.width(10.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(entry.name, maxLines = if (compact) 2 else 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                val subtitle = note ?: if (entry.folder) "" else bytes(context, entry.bytes)
                if (subtitle.isNotEmpty()) Text(subtitle, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = menu) { Icon(Icons.Default.Menu, l(Label.Properties)) }
        }
    }
}

internal fun LazyListScope.indexedRows(rows: List<Indexed>, open: (Indexed) -> Unit, confidence: Boolean = false) {
    if (rows.isEmpty()) item { EmptyCard() }
    items(rows.size) { index ->
        val row = rows[index]
        val subtitle = if (confidence) row.match.category + " · " + row.match.confidence + "% · " + row.path else row.path
        EntryCard(row.entry, subtitle, false, { open(row) }, { open(row) })
    }
}

@Composable
internal fun TabRowControls(names: List<String>, active: Int, select: (Int) -> Unit, add: () -> Unit, close: () -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        names.forEachIndexed { i, name -> FilterChip(i == active, { select(i) }, label = { Text(name, maxLines = 1) }) }
        IconButton(onClick = add) { Icon(Icons.Default.Add, l(Label.NewTab)) }
        if (names.size > 1) TextButton(onClick = close) { Text(l(Label.CloseTab)) }
    }
}

@Composable
internal fun BatchBar(count: Int, clear: () -> Unit, copy: (Boolean) -> Unit, trash: () -> Unit, rename: () -> Unit) {
    Column {
        Text("$count · " + l(Label.Count))
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            TextButton(onClick = clear) { Text(l(Label.Clear)) }
            TextButton(onClick = { copy(false) }, enabled = count > 0) { Text(l(Label.Copy)) }
            TextButton(onClick = { copy(true) }, enabled = count > 0) { Text(l(Label.Move)) }
            TextButton(onClick = rename, enabled = count > 0) { Text(l(Label.BatchRename)) }
            TextButton(onClick = trash, enabled = count > 0) { Text(l(Label.ToTrash)) }
        }
    }
}

@Composable
internal fun DriveCard(drive: Drive, usage: Long?, open: () -> Unit, edit: () -> Unit, remove: () -> Unit) {
    val context = LocalContext.current
    Card {
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(35.dp).background(tokenColors[drive.color.coerceIn(0, 3)], RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center) {
                Text("▣", color = Color(0xFF18332C))
            }
            Column(Modifier.weight(1f)) {
                Text(drive.name, style = MaterialTheme.typography.titleMedium)
                Text(if (drive.mapping.isNotEmpty()) l(Label.Mapped) else l(Label.Logical) + " · " + drive.category,
                    style = MaterialTheme.typography.bodySmall)
                if (usage != null) Text(bytes(context, usage),
                    style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = open) { Text(l(Label.Open)) }
        }
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            TextButton(onClick = edit) { Text(l(Label.EditDrive)) }
            TextButton(onClick = remove) { Text(l(Label.Remove)) }
        }
    }
}

@Composable
internal fun IndexedSearch(data: LibraryData, roots: List<Entry>, revision: Int, open: (Indexed) -> Unit) {
    var query by remember { mutableStateOf("") }
    var filters by remember { mutableStateOf(false) }
    var extension by remember { mutableStateOf("") }
    var min by remember { mutableStateOf("") }
    var days by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("") }
    var root by remember { mutableStateOf("") }
    var history by remember { mutableStateOf(data.recentSearches()) }
    var matches by remember { mutableStateOf(emptyList<Indexed>()) }
    LaunchedEffect(query, extension, min, days, category, root, revision) {
        delay(180)
        val threshold = min.toLongOrNull()?.coerceIn(0, 10_000_000)?.times(1024 * 1024) ?: 0L
        val after = days.toLongOrNull()?.coerceIn(1, 50_000)?.let { System.currentTimeMillis() - it * 86_400_000L } ?: 0L
        matches = withContext(Dispatchers.IO) {
            runCatching { data.search(query, SearchFilter(category.trim(), extension.trim(), threshold, root, after), limit = 70) }.getOrDefault(emptyList())
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(query, { query = it }, singleLine = true, label = { Text(l(Label.SearchAll)) },
            leadingIcon = { Icon(Icons.Default.Search, null) }, modifier = Modifier.fillMaxWidth())
        Row {
            TextButton(onClick = { filters = !filters }) { Text(l(Label.Filters)) }
            TextButton(onClick = { if (query.isNotBlank()) { data.rememberSearch(query.trim()); history = data.recentSearches() } }) { Text(l(Label.Save)) }
        }
        if (filters) {
            val fields = listOf(Triple(extension, { value: String -> extension = value }, Label.Extension),
                Triple(min, { value: String -> min = value }, Label.MinSize),
                Triple(days, { value: String -> days = value }, Label.Days),
                Triple(category, { value: String -> category = value }, Label.Category))
            fields.forEach { (value, change, label) ->
                OutlinedTextField(value, change, label = { Text(l(label)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                roots.forEach { entry ->
                    FilterChip(root == entry.root.toString(), { root = if (root == entry.root.toString()) "" else entry.root.toString() },
                        label = { Text(entry.name) })
                }
            }
        }
        if (query.isBlank() && history.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                history.forEach { term -> AssistChip({ query = term }, label = { Text(term) }) }
            }
        }
        if (matches.isEmpty()) EmptyCard(l(Label.SearchHelp))
        matches.forEach { row -> EntryCard(row.entry, row.path, false, {
            if (query.isNotBlank()) data.rememberSearch(query)
            open(row)
        }, { open(row) }) }
    }
}

internal fun indexedFolderSizes(index: List<Indexed>): Map<String, Long> {
    val entries = index.associateBy { it.entry.uri.toString() }
    val totals = HashMap<String, Long>()
    index.sortedByDescending { it.path.count { char -> char == '/' } }.forEach { row ->
        val parent = row.entry.parent?.toString() ?: return@forEach
        val own = if (row.entry.folder) totals[row.entry.uri.toString()] ?: 0L else row.entry.bytes.coerceAtLeast(0)
        totals[parent] = (totals[parent] ?: 0L) + own
    }
    return totals.filterKeys { entries[it]?.entry?.folder == true || it !in entries }
}

internal fun LazyListScope.analysis(index: List<Indexed>, volumes: List<Volume>, data: LibraryData, revision: Int,
    open: (Indexed) -> Unit) {
    item { StorageBanner(volumes) }
    val files = index.filterNot { it.entry.folder }
    val total = files.sumOf { it.entry.bytes.coerceAtLeast(0) }
    val groups = files.groupBy { it.entry.kind }.mapValues { row -> row.value.sumOf { it.entry.bytes.coerceAtLeast(0) } }
    item {
        val context = LocalContext.current
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Heading(l(Label.IndexedUsage))
            Text(bytes(context, total) + " · ${files.size} " + l(Label.Count))
            UsageChart(groups, files, open)
        }
    }
    item { Heading(l(Label.Largest)) }
    indexedRows(files.sortedByDescending { it.entry.bytes }.take(20), open)
    val folders = indexedFolderSizes(index)
    item { Heading(l(Label.LargestFolders)) }
    indexedRows(index.filter { it.entry.folder }.sortedByDescending { folders[it.entry.uri.toString()] ?: 0 }.take(15), open)
    item {
        val context = LocalContext.current
        var history by remember { mutableStateOf(emptyList<Pair<Long, Long>>()) }
        LaunchedEffect(revision) {
            history = withContext(Dispatchers.IO) { data.history() }
        }
        Heading(l(Label.History))
        history.forEach { (date, size) ->
            Text(DateFormat.getDateTimeInstance().format(Date(date)) + " · " + bytes(context, size),
                Modifier.padding(vertical = 4.dp))
        }
    }
}

@Composable
private fun UsageChart(groups: Map<Kind, Long>, files: List<Indexed>, open: (Indexed) -> Unit) {
    val total = groups.values.sum()
    val context = LocalContext.current
    var active by remember { mutableStateOf<Kind?>(null) }
    if (total <= 0L) return
    Canvas(Modifier.size(116.dp).padding(8.dp)) {
        var start = -90f
        groups.entries.forEachIndexed { i, entry ->
            val sweep = 360f * (entry.value.toDouble() / total).toFloat()
            drawArc(tokenColors[i % tokenColors.size], start, sweep, false, style = Stroke(14.dp.toPx()))
            start += sweep
        }
    }
    groups.entries.forEach { (kind, size) ->
        val fraction = (size.toDouble() / total).toFloat()
        TextButton(onClick = { active = if (active == kind) null else kind }) {
            Text(l(Label.valueOf(kind.name)) + " · " + bytes(context, size))
        }
        LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
        if (active == kind) files.filter { it.entry.kind == kind }.sortedByDescending { it.entry.bytes }.take(8).forEach { row ->
            EntryCard(row.entry, row.path, false, { open(row) }, { open(row) })
        }
    }
}

internal fun isDownload(path: String): Boolean = path.split('/').dropLast(1).any {
    it.equals("Download", true) || it.equals("Downloads", true)
}

internal fun LazyListScope.cleaner(index: List<Indexed>, open: (Indexed) -> Unit) {
    val cutoff = System.currentTimeMillis() - 90L * 86_400_000L
    val files = index.filterNot { it.entry.folder }
    val groups = linkedMapOf(
        Label.Largest to files.sortedByDescending { it.entry.bytes }.filter { it.entry.bytes > 50L * 1024L * 1024L },
        Label.OldDownloads to files.filter { it.entry.modified in 1 until cutoff && isDownload(it.path) },
        Label.OldApks to files.filter { it.entry.modified in 1 until cutoff && it.entry.kind == Kind.Installers },
        Label.Temporary to files.filter { it.entry.name.endsWith(".tmp", true) || it.entry.name.endsWith(".part", true) },
        Label.EmptyFolders to index.filter { it.empty }
    )
    groups.forEach { (label, rows) ->
        item { Heading(l(label)) }
        indexedRows(rows.take(30), open)
    }
}

@Composable
internal fun TrashList(data: LibraryData, revision: Int, onRestore: (TrashRecord) -> Unit, onAlternate: (TrashRecord) -> Unit,
    onDiscard: (TrashRecord) -> Unit) {
    var records by remember { mutableStateOf(emptyList<TrashRecord>()) }
    LaunchedEffect(revision) {
        records = withContext(Dispatchers.IO) { data.trash() }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(l(Label.TrashNote))
        if (records.isEmpty()) EmptyCard()
        records.take(100).forEach { record ->
            Card {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Text(record.name, style = MaterialTheme.typography.titleMedium)
                    Text(DateFormat.getDateTimeInstance().format(Date(record.date)), style = MaterialTheme.typography.bodySmall)
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        TextButton(onClick = { onRestore(record) }) { Text(l(Label.Restore)) }
                        TextButton(onClick = { onAlternate(record) }) { Text(l(Label.RestoreHere)) }
                        TextButton(onClick = { onDiscard(record) }) { Text(l(Label.Delete)) }
                    }
                }
            }
        }
    }
}
