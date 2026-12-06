package dev.ziar.zsmart

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal fun categoryLabel(kind: Kind): Label = Label.valueOf(kind.name)

private val dashboardCategories = listOf(Label.Images, Label.Videos, Label.Audio, Label.Documents, Label.Downloads,
    Label.Installers, Label.Archives, Label.Projects, Label.Other)

private val categoryInk = mapOf(
    Label.Images to Color(0xFF5F39BA), Label.Videos to Color(0xFF1659AB), Label.Audio to Color(0xFF08766C),
    Label.Documents to Color(0xFF89570F), Label.Downloads to Color(0xFF285688), Label.Installers to Color(0xFF32744C),
    Label.Archives to Color(0xFFBC492F), Label.Projects to Color(0xFF7E438A), Label.Other to Color(0xFF516482)
)

private val categoryWash = mapOf(
    Label.Images to Color(0xFFEDE4FF), Label.Videos to Color(0xFFDBEAFF), Label.Audio to Color(0xFFD1F1EA),
    Label.Documents to Color(0xFFFFECD3), Label.Downloads to Color(0xFFDDE9F7), Label.Installers to Color(0xFFDCF4E3),
    Label.Archives to Color(0xFFFCE2DC), Label.Projects to Color(0xFFF1E2F6), Label.Other to Color(0xFFE4EAF4)
)

@Composable
internal fun FileMark(label: Label, modifier: Modifier, tint: Color) {
    Canvas(modifier) {
        scale(size.width / 24f, size.height / 24f, Offset.Zero) {
            val stroke = Stroke(1.8f, cap = StrokeCap.Round)
            fun line(ax: Float, ay: Float, bx: Float, by: Float) =
                drawLine(tint, Offset(ax, ay), Offset(bx, by), stroke.width, StrokeCap.Round)
            fun outline(path: Path) = drawPath(path, tint, style = stroke)
            fun box(x: Float, y: Float, w: Float, h: Float) =
                drawRoundRect(tint, Offset(x, y), Size(w, h), CornerRadius(2f), style = stroke)
            when (label) {
                Label.Images -> {
                    box(3f, 4f, 18f, 16f)
                    drawCircle(tint, 1.8f, Offset(9f, 9f))
                    outline(Path().apply { moveTo(4f, 17f); lineTo(9f, 13f); lineTo(12f, 16f); lineTo(16f, 11f); lineTo(20f, 15f) })
                }
                Label.Videos -> {
                    box(3f, 5f, 18f, 14f)
                    drawPath(Path().apply { moveTo(10f, 8f); lineTo(16f, 12f); lineTo(10f, 16f); close() }, tint)
                }
                Label.Audio -> {
                    outline(Path().apply { moveTo(8f, 17f); lineTo(8f, 6f); lineTo(19f, 4f); lineTo(19f, 15f) })
                    line(8f, 9f, 19f, 7f)
                    drawOval(tint, Offset(3f, 15f), Size(6f, 4f))
                    drawOval(tint, Offset(14f, 13f), Size(6f, 4f))
                }
                Label.Documents -> {
                    outline(Path().apply { moveTo(6f, 3f); lineTo(14f, 3f); lineTo(19f, 8f); lineTo(19f, 21f); lineTo(6f, 21f); close() })
                    line(14f, 3f, 14f, 8f); line(14f, 8f, 19f, 8f)
                    line(9f, 13f, 16f, 13f); line(9f, 17f, 15f, 17f)
                }
                Label.Downloads -> {
                    line(12f, 3f, 12f, 15f); line(7f, 10f, 12f, 15f); line(17f, 10f, 12f, 15f)
                    outline(Path().apply { moveTo(4f, 16f); lineTo(4f, 20f); lineTo(20f, 20f); lineTo(20f, 16f) })
                }
                Label.Installers -> {
                    box(6f, 8f, 12f, 12f); line(8f, 5f, 10f, 8f); line(16f, 5f, 14f, 8f)
                    drawCircle(tint, 1f, Offset(10f, 12f)); drawCircle(tint, 1f, Offset(14f, 12f))
                }
                Label.Archives -> {
                    box(4f, 7f, 16f, 13f); box(3f, 4f, 18f, 4f); line(10f, 12f, 14f, 12f)
                }
                Label.Projects -> {
                    line(8f, 7f, 3f, 12f); line(3f, 12f, 8f, 17f)
                    line(16f, 7f, 21f, 12f); line(21f, 12f, 16f, 17f); line(14f, 5f, 10f, 19f)
                }
                Label.Duplicates -> { box(7f, 7f, 13f, 13f); line(4f, 16f, 4f, 4f); line(4f, 4f, 16f, 4f) }
                Label.Files, Label.AddFolder, Label.Access -> outline(Path().apply {
                    moveTo(3f, 6f); lineTo(9f, 6f); lineTo(11f, 9f); lineTo(21f, 9f); lineTo(21f, 20f); lineTo(3f, 20f); close()
                })
                else -> listOf(6f, 12f, 18f).forEach { x -> drawCircle(tint, 1.5f, Offset(x, 12f)) }
            }
        }
    }
}

@Composable
internal fun AccessWelcome(request: () -> Unit, chooseFolder: () -> Unit, skip: () -> Unit, language: (String) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding(), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(20.dp)) {
                FileMark(Label.Files, Modifier.padding(15.dp).size(34.dp), MaterialTheme.colorScheme.onSecondaryContainer)
            }
            Text("Z Smart Files Pro", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
            Text(l(Label.WelcomeStorage), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(l(Label.WelcomeStorageDetail), style = MaterialTheme.typography.bodyLarge)
            Button(onClick = request, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(l(Label.AllFilesAccess)) }
            OutlinedButton(onClick = chooseFolder, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(l(Label.AddFolder)) }
            TextButton(onClick = skip) { Text(l(Label.Later)) }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("en" to "English", "ps" to "پښتو", "fa" to "دری").forEach { (code, name) ->
                    FilterChip(LocalLanguage.current == code, { language(code) }, label = { Text(name) })
                }
            }
        }
    }
}

@Composable
internal fun DashboardSearch(search: () -> Unit) {
    Surface(onClick = search, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Default.Search, null, tint = MaterialTheme.colorScheme.primary)
            Text(l(Label.SearchAll), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun StorageOverview(volumes: List<Volume>, analyze: (() -> Unit)?) {
    val context = LocalContext.current
    var page by remember { mutableIntStateOf(0) }
    val volume = volumes.getOrNull(page) ?: volumes.firstOrNull()
    val used = volume?.let { (it.total - it.available).coerceAtLeast(0) } ?: 0
    val ratio = (used.toFloat() / (volume?.total ?: 1L).coerceAtLeast(1)).coerceIn(0f, 1f)
    val highlight = Color(0xFF9BEBD9)
    val pale = Color(0xFFE3ECFD)
    val shape = RoundedCornerShape(28.dp)
    Box(Modifier.fillMaxWidth().clip(shape).background(Brush.linearGradient(
        listOf(Color(0xFF101A39), Color(0xFF203D73), Color(0xFF17596E))
    ))) {
        Canvas(Modifier.matchParentSize()) {
            drawCircle(Color(0x1763E2D4), radius = size.width * .43f, center = Offset(size.width * 1.06f, size.height * .22f))
            drawCircle(Color(0x1B8AAEFF), radius = size.width * .53f,
                center = Offset(size.width * 1.08f, size.height * .40f), style = Stroke(1.dp.toPx()))
        }
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(l(Label.Storage), Modifier.weight(1f), color = pale, style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold)
                if (analyze != null) TextButton(onClick = analyze, colors = ButtonDefaults.textButtonColors(contentColor = highlight)) {
                    Text(l(Label.Analyzer), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (volume != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(bytes(context, volume.available), color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Black,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(l(Label.Free), color = highlight, style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(9.dp))
                        Text(bytes(context, used) + " / " + bytes(context, volume.total), color = pale,
                            style = MaterialTheme.typography.bodySmall)
                    }
                    Box(Modifier.size(78.dp), contentAlignment = Alignment.Center) {
                        Canvas(Modifier.fillMaxSize()) {
                            val w = 7.dp.toPx()
                            val gap = Offset(w / 2, w / 2)
                            val d = Size(size.width - w, size.height - w)
                            drawArc(Color(0x467EABDE), -90f, 360f, false, gap, d, style = Stroke(w))
                            if (ratio > 0f) drawArc(highlight, -90f, ratio * 360f, false, gap, d, style = Stroke(w, cap = StrokeCap.Round))
                        }
                        Text("${(ratio * 100).toInt()}%", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    volumes.forEachIndexed { i, disk ->
                        val selected = (volumes.getOrNull(page)?.let { page } ?: 0) == i
                        FilterChip(selected, { page = i }, label = { Text(disk.name) }, colors = FilterChipDefaults.filterChipColors(
                            labelColor = pale, selectedLabelColor = Color(0xFF122943), selectedContainerColor = highlight
                        ))
                    }
                }
            }
        }
    }
}

internal fun rowsForCategory(rows: List<Indexed>, label: Label, hidden: Boolean): List<Indexed> = rows.filter { row ->
    !row.entry.folder && (hidden || !hiddenCatalogPath(row.path)) &&
        if (label == Label.Downloads) isDownload(row.path) else categoryLabel(row.entry.kind) == label
}

internal fun hiddenCatalogPath(path: String): Boolean = path.split('/').any { it.startsWith(".") }

@Composable
internal fun DashboardCategories(stats: Map<Label, Pair<Int, Long>>, open: (Label) -> Unit) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DashboardCategoryBar(stats)
        dashboardCategories.chunked(3).forEachIndexed { row, labels ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                labels.forEach { label ->
                    val (count, size) = stats[label] ?: (0 to 0L)
                    val ink = categoryInk.getValue(label)
                    val wash = categoryWash.getValue(label)
                    val title = l(label)
                    Surface(onClick = { open(label) }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(19.dp),
                        color = if (row == 0) wash else MaterialTheme.colorScheme.surface, tonalElevation = if (row == 0) 0.dp else 1.dp) {
                        Column(Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Box(Modifier.size(34.dp).background(if (row == 0) Color.White.copy(alpha = .71f) else wash,
                                RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) {
                                FileMark(label, Modifier.size(22.dp), ink)
                            }
                            Text(title, color = if (row == 0) Color(0xFF1F2545) else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelLarge)
                            Text(if (count == 0) "0" else "$count · ${bytes(context, size)}",
                                color = if (row == 0) Color(0xFF3F4966) else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DashboardCategoryBar(stats: Map<Label, Pair<Int, Long>>) {
    val labels = dashboardCategories.filterNot { it == Label.Downloads }
    val total = labels.sumOf { stats[it]?.second ?: 0L }
    if (total <= 0) return
    Row(Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(8.dp))) {
        labels.forEach { label ->
            val bytes = stats[label]?.second ?: 0L
            if (bytes > 0) Box(Modifier.weight(bytes.toFloat() / total.toFloat()).fillMaxHeight().background(categoryInk.getValue(label)))
        }
    }
}

@Composable
internal fun DuplicateShortcut(groups: List<List<Indexed>>?, finding: Boolean, open: () -> Unit) {
    val context = LocalContext.current
    val size = groups?.sumOf { group -> group.first().entry.bytes.coerceAtLeast(0) * (group.size - 1) }
    Surface(onClick = open, modifier = Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(20.dp)) {
        Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(11.dp)).background(MaterialTheme.colorScheme.surface),
                contentAlignment = Alignment.Center) {
                FileMark(Label.Duplicates, Modifier.size(22.dp), MaterialTheme.colorScheme.primary)
            }
            Column(Modifier.weight(1f)) {
                Text(l(Label.Duplicates), fontWeight = FontWeight.Bold)
                Text(when {
                    finding -> l(Label.DuplicateChecking)
                    size != null -> l(Label.Savings) + " · " + bytes(context, size)
                    else -> l(Label.FindDuplicates)
                }, style = MaterialTheme.typography.bodySmall)
            }
            Text("›", fontSize = 24.sp, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
internal fun PreferencesGroup(title: Label, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(l(title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold)
        Surface(shape = RoundedCornerShape(21.dp), color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), content = content)
        }
    }
}

@Composable
internal fun PreferenceControl(title: Label, description: Label, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(l(title), fontWeight = FontWeight.SemiBold)
            Text(l(description), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(enabled, onCheckedChange = change, modifier = Modifier.preferenceSemantics(l(title)))
    }
}

@Composable
internal fun AccessStatus(granted: Boolean, open: () -> Unit) {
    Surface(onClick = open, shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(Modifier.fillMaxWidth().padding(13.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (granted) Icon(Icons.Default.Check, null)
            else FileMark(Label.Access, Modifier.size(23.dp), MaterialTheme.colorScheme.primary)
            Column {
                Text(l(Label.AllFilesAccess), fontWeight = FontWeight.Bold)
                Text(l(if (granted) Label.AccessOn else Label.AccessOff), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

private fun Modifier.preferenceSemantics(label: String): Modifier =
    this.semantics { contentDescription = label }
