package dev.ziar.zsmart

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.os.Bundle
import android.os.Build
import android.Manifest
import android.net.Uri
import android.provider.Settings
import android.provider.DocumentsContract.Document as Column
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val storage = SafStorage(applicationContext)
        val data = LibraryData(applicationContext, storage)
        setContent { SmartFiles(this, storage, data) }
    }
}

private enum class Section(val label: Label) {
    Home(Label.Home), Files(Label.Files), Tools(Label.Tools), Menu(Label.SettingsTitle)
}

private enum class Panel(val label: Label) {
    Search(Label.SearchAll), Access(Label.Access), Analyzer(Label.Analyzer), Duplicates(Label.Duplicates),
    Cleaner(Label.Cleaner), Organizer(Label.Organizer), Rules(Label.Rules), Trash(Label.Trash), Operations(Label.Operations), Results(Label.Files)
}

private data class BrowserTab(val id: String = UUID.randomUUID().toString(), val path: List<Entry> = emptyList())
private data class Transfer(val entries: List<Entry>, val move: Boolean)
private data class Prompt(
    val title: String, val body: String = "", val fields: List<Pair<String, String>> = emptyList(),
    val submit: (List<String>) -> Unit
)

internal val LocalLanguage = compositionLocalOf { "en" }
@Composable internal fun l(label: Label): String = label.text(LocalLanguage.current)
private val accents = listOf(Color(0xFF2855A3), Color(0xFF107565), Color(0xFF8A3C60), Color(0xFF91611B))
private val lightAccents = listOf(Color(0xFFADC8FF), Color(0xFF78E6C2), Color(0xFFFFADC9), Color(0xFFFFCD82))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SmartFiles(activity: ComponentActivity, storage: SafStorage, data: LibraryData) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val audio = remember { AudioDesk(context.applicationContext) }
    var deviceAccess by remember { mutableStateOf(storage.hasDeviceAccess()) }
    var accessPromptSeen by remember { mutableStateOf(data.preference("access-intro", "false") == "true") }
    var autoScan by remember { mutableStateOf(data.preference("auto-scan", "true") == "true") }
    val catalogWake = remember { Channel<Unit>(Channel.CONFLATED) }
    var rootsLoaded by remember { mutableStateOf(false) }
    var rootsRefresh by remember { mutableIntStateOf(0) }
    var catalogRevision by remember { mutableIntStateOf(0) }
    var manualCatalog by remember { mutableStateOf(false) }
    var catalogBusy by remember { mutableStateOf(false) }
    var manualScanJob by remember { mutableStateOf<Job?>(null) }
    var catalogProgress by remember { mutableIntStateOf(0) }
    var duplicateWork by remember { mutableStateOf<Job?>(null) }
    val finding = duplicateWork != null
    var media by remember { mutableStateOf<Pair<Entry, List<Entry>>?>(null) }
    var lang by remember { mutableStateOf(data.preference("language", "en")) }
    var theme by remember { mutableStateOf(data.preference("theme", "system")) }
    var accent by remember { mutableIntStateOf(data.preference("accent", "0").toIntOrNull()?.coerceIn(0, 3) ?: 0) }
    var section by remember { mutableStateOf(Section.Home) }
    var panel by remember { mutableStateOf<Panel?>(null) }
    var tabs by remember { mutableStateOf(listOf(BrowserTab())) }
    var tabIndex by remember { mutableIntStateOf(0) }
    val directory = tabs[tabIndex].path.lastOrNull()
    var revision by remember { mutableIntStateOf(0) }
    var prompt by remember { mutableStateOf<Prompt?>(null) }
    var selection by remember { mutableStateOf(emptySet<String>()) }
    var transfer by remember { mutableStateOf<Transfer?>(null) }
    var active by remember { mutableStateOf<Entry?>(null) }
    var detail by remember { mutableStateOf<Indexed?>(null) }
    var work by remember { mutableStateOf<Job?>(null) }
    var notice by remember { mutableStateOf("") }
    var resultLabel by remember { mutableStateOf("") }
    var resultRows by remember { mutableStateOf(emptyList<Indexed>()) }
    var category by remember { mutableStateOf<Label?>(null) }
    var duplicates by remember { mutableStateOf<Pair<List<List<Indexed>>, Int>?>(null) }
    var scanStatus by remember { mutableStateOf<ScanReport?>(null) }
    var withContent by remember { mutableStateOf(data.preference("deep-scan", "false") == "true") }
    var hidden by remember { mutableStateOf(data.preference("hidden", "false") == "true") }
    var grid by remember { mutableStateOf(data.preference("browser-grid", "false") == "true") }
    var sort by remember { mutableStateOf(Label.Name) }
    var quickFilter by remember { mutableStateOf("") }
    var previewEntry by remember { mutableStateOf<Entry?>(null) }
    var zipToExtract by remember { mutableStateOf<Pair<Entry, String>?>(null) }
    var trashToRestore by remember { mutableStateOf<TrashRecord?>(null) }

    var roots by remember { mutableStateOf(emptyList<Entry>()) }
    var volumes by remember { mutableStateOf(emptyList<Volume>()) }
    var indexedSnapshot by remember { mutableStateOf(emptyList<Indexed>()) }
    val grantedUris = remember(roots, deviceAccess) { roots.filter { deviceAccess || !storage.isDevice(it.root) }.map { it.root }.toSet() }
    val index = remember(indexedSnapshot, grantedUris) { indexedSnapshot.filter { it.entry.root in grantedUris } }
    val visibleIndex = remember(index, hidden) { if (hidden) index else index.filterNot { hiddenCatalogPath(it.path) } }
    val categoryRows = remember(visibleIndex, category) { category?.let { rowsForCategory(visibleIndex, it, true).sortedByDescending { row -> row.entry.modified } }.orEmpty() }
    val categoryStats = remember(visibleIndex) {
        val files = visibleIndex.filterNot { it.entry.folder }
        val byKind = files.groupBy { categoryLabel(it.entry.kind) }.toMutableMap()
        byKind[Label.Downloads] = files.filter { isDownload(it.path) }
        byKind.mapValues { (_, list) -> list.size to list.sumOf { it.entry.bytes.coerceAtLeast(0) } }
    }
    var rows by remember(directory) { mutableStateOf(emptyList<Entry>()) }
    LaunchedEffect(deviceAccess, rootsRefresh) {
        val snapshot = withContext(Dispatchers.IO) {
            runCatching { storage.roots() }.getOrDefault(emptyList()) to
                runCatching { storage.volumes() }.getOrDefault(emptyList())
        }
        roots = snapshot.first
        volumes = snapshot.second
        rootsLoaded = true
        catalogWake.trySend(Unit)
    }
    LaunchedEffect(catalogRevision) {
        val saved = withContext(Dispatchers.IO) { runCatching { data.all() }.getOrNull() }
        if (saved != null) indexedSnapshot = saved
    }
    LaunchedEffect(directory, revision, deviceAccess, rootsRefresh) {
        val current = directory
        rows = if (current == null) emptyList() else withContext(Dispatchers.IO) {
            runCatching { storage.children(current) }.getOrDefault(emptyList())
        }
        if (current != null) {
            storage.changedFolder(current.root, current.uri)
            catalogWake.trySend(Unit)
        }
    }
    val folderSizes = remember(index) { indexedFolderSizes(index) }
    val latestFiles = remember(visibleIndex) { visibleIndex.asSequence().filterNot { it.entry.folder }
        .sortedByDescending { it.entry.modified }.take(8).toList() }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(notice) {
        if (notice.isNotEmpty()) {
            snackbar.showSnackbar(notice)
            notice = ""
        }
    }
    val t: (Label) -> String = { it.text(lang) }

    fun runTask(refresh: Boolean = true, reindex: Boolean = false, action: suspend () -> Unit) {
        if (work?.isActive == true) return
        if (reindex) {
            duplicateWork?.cancel()
            duplicates = null
        }
        work = scope.launch {
            try {
                withContext(Dispatchers.IO) { action() }
                if (refresh) notice = t(Label.Done)
            } catch (e: CancellationException) {
                notice = t(Label.Canceled)
            } catch (e: Exception) {
                notice = t(when (e) {
                    is NameTaken -> Label.Conflict
                    is InvalidName -> Label.Invalid
                    is OperationUnsupported -> Label.Unsupported
                    is CopyRetained -> Label.Retained
                    else -> Label.Error
                })
            } finally {
                if (refresh) revision++
                if (reindex) {
                    catalogRevision++
                    catalogWake.trySend(Unit)
                }
                work = null
            }
        }
    }

    fun dismissIntro() {
        accessPromptSeen = true
        data.preference("access-intro", "true", true)
    }

    DisposableEffect(activity, audio) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val current = storage.hasDeviceAccess()
                if (current != deviceAccess) {
                    deviceAccess = current
                    duplicateWork?.cancel()
                    duplicates = null
                    if (current) dismissIntro() else {
                        audio.stop()
                        media = null
                    }
                }
                rootsRefresh++
            }
            if (event == Lifecycle.Event.ON_START) audio.setForeground(true)
            if (event == Lifecycle.Event.ON_STOP) audio.setForeground(false)
        }
        activity.lifecycle.addObserver(observer)
        onDispose {
            activity.lifecycle.removeObserver(observer)
            audio.stop()
        }
    }

    DisposableEffect(deviceAccess, autoScan) {
        if (!deviceAccess || !autoScan) return@DisposableEffect onDispose {}
        val resolver = context.contentResolver
        var notification: Job? = null
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                notification?.cancel()
                notification = scope.launch {
                    delay(700)
                    catalogWake.trySend(Unit)
                }
            }
        }
        runCatching {
            resolver.registerContentObserver(MediaStore.Files.getContentUri("external"), true, observer)
            if (Build.VERSION.SDK_INT >= 30) {
                MediaStore.getExternalVolumeNames(context).forEach { volume ->
                    resolver.registerContentObserver(MediaStore.Files.getContentUri(volume), true, observer)
                }
            }
        }
        onDispose {
            notification?.cancel()
            resolver.unregisterContentObserver(observer)
        }
    }

    val accessSettings = rememberLauncherForActivityResult(StartActivityForResult()) {
        deviceAccess = storage.hasDeviceAccess()
        if (deviceAccess) dismissIntro()
    }
    val legacyPermissions = rememberLauncherForActivityResult(RequestMultiplePermissions()) {
        deviceAccess = storage.hasDeviceAccess()
        if (deviceAccess) dismissIntro()
    }
    fun requestAccess() {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                accessSettings.launch(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.fromParts("package", context.packageName, null)))
            } catch (_: ActivityNotFoundException) {
                try {
                    accessSettings.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                } catch (_: ActivityNotFoundException) {
                    notice = t(Label.Error)
                }
            }
        } else {
            legacyPermissions.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE))
        }
    }
    val picker = rememberLauncherForActivityResult(OpenDocumentTree()) { uri ->
        if (uri != null) runTask(reindex = true) {
            storage.addRoot(uri)
            withContext(Dispatchers.Main) { dismissIntro(); rootsRefresh++ }
        }
    }

    fun findDuplicates() {
        if (duplicateWork != null) return
        duplicateWork = scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val allowed = storage.roots().map { it.root.toString() }
                    data.duplicates(allowed) {}
                }
                duplicates = result
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                notice = t(Label.Error)
            } finally {
                duplicateWork = null
            }
        }
    }

    LaunchedEffect(Unit) {
        // Only this worker updates catalog snapshots. File actions and navigation stay independent.
        val attempted = hashSetOf<String>()
        while (true) {
            catalogWake.receive()
            if (!rootsLoaded || roots.isEmpty()) continue
            val available = roots
            attempted.retainAll(available.map { it.root.toString() }.toSet())
            val requested = manualCatalog
            manualCatalog = false
            val deep = requested && withContent
            val syncMedia = autoScan || requested
            val changed = storage.takeCatalogChanges()
            if (requested) { catalogBusy = true; catalogProgress = 0 }
            try {
                if (syncMedia || indexedSnapshot.isEmpty()) {
                    val mediaChanged = withContext(Dispatchers.IO) {
                        runCatching { data.syncSystemCatalog(available) }.getOrElse {
                            if (it is CancellationException) throw it
                            false
                        }
                    }
                    if (mediaChanged) catalogRevision++
                }
                val selected = if (requested) available else withContext(Dispatchers.IO) {
                    val needed = rootsNeedingBootstrap(available.map { it.root.toString() }, data.initializedRoots() + attempted)
                    available.filter { it.root.toString() in needed }
                }
                if (selected.isNotEmpty()) {
                    attempted.addAll(selected.map { it.root.toString() })
                    if (requested) {
                        scanStatus = supervisorScope {
                            val task = async(Dispatchers.IO) {
                                data.scan(selected, deep) { count -> scope.launch { catalogProgress = count } }
                            }
                            manualScanJob = task
                            try {
                                task.await()
                            } catch (_: CancellationException) {
                                currentCoroutineContext().ensureActive()
                                null
                            } finally {
                                manualScanJob = null
                            }
                        }
                    } else withContext(Dispatchers.IO) {
                        data.scan(selected, false) {}
                    }
                    catalogRevision++
                }
                var directoryChanged = false
                withContext(Dispatchers.IO) {
                    changed.forEach { (root, uri, includeNewFolders) ->
                        val source = available.firstOrNull { it.root == root } ?: return@forEach
                        val updated = runCatching { data.reconcileFolder(source, uri, includeNewFolders) }.getOrElse {
                            if (it is CancellationException) throw it
                            false
                        }
                        directoryChanged = directoryChanged || updated
                    }
                }
                if (directoryChanged) catalogRevision++
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                if (requested) notice = t(Label.Error)
            } finally {
                if (requested) catalogBusy = false
            }
        }
    }

    fun requestCatalog() {
        if (!catalogBusy && roots.isNotEmpty()) {
            manualCatalog = true
            catalogWake.trySend(Unit)
        }
    }

    fun openDuplicates() {
        panel = Panel.Duplicates
    }

    fun openFile(entry: Entry, share: Boolean = false, playlist: List<Entry> = emptyList()) {
        if (!share) {
            when (entry.kind) {
                Kind.Audio -> {
                    audio.play(entry, playlist)
                    data.recordOpen(entry)
                    return
                }
                Kind.Images, Kind.Videos -> {
                    audio.pause()
                    media = entry to (playlist.ifEmpty { listOf(entry) })
                    data.recordOpen(entry)
                    return
                }
                else -> Unit
            }
        }
        val intent = if (share) Intent(Intent.ACTION_SEND).apply {
            type = entry.mime
            putExtra(Intent.EXTRA_STREAM, entry.uri)
        } else Intent(Intent.ACTION_VIEW).setDataAndType(entry.uri, entry.mime)
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        intent.clipData = ClipData.newUri(context.contentResolver, entry.name, entry.uri)
        try {
            context.startActivity(Intent.createChooser(intent, null))
            if (!share) {
                data.recordOpen(entry)
                revision++
            }
        } catch (_: ActivityNotFoundException) {
            notice = t(Label.NoViewer)
        } catch (_: SecurityException) {
            notice = t(Label.Error)
        }
    }

    fun folderPath(path: List<Entry>) {
        tabs = tabs.mapIndexed { i, tab -> if (i == tabIndex) tab.copy(path = path) else tab }
        selection = emptySet()
        quickFilter = ""
    }
    fun jump(entry: Entry) {
        val root = roots.firstOrNull { it.root == entry.root }
        folderPath(if (root != null && root.uri != entry.uri) listOf(root, entry) else listOf(entry))
        section = Section.Files
        panel = null
    }
    fun openResult(row: Indexed) {
        if (row.entry.folder) jump(row.entry) else detail = row
    }
    fun results(title: String, found: List<Indexed>) {
        category = null
        resultLabel = title
        resultRows = found
        panel = Panel.Results
    }
    fun openCategory(label: Label) {
        category = label
        resultLabel = t(label)
        panel = Panel.Results
    }

    fun editRule() {
        prompt = Prompt(t(Label.AddRule), fields = listOf(t(Label.Category) to "", t(Label.Keyword) to "")) { values ->
            val category = values[0].trim()
            val keyword = values[1].trim()
            if (category.isBlank() || keyword.isBlank()) notice = t(Label.Invalid)
            else runTask(reindex = true) {
                data.saveRules(data.rules() + Rule(category, keyword))
                data.reclassify()
            }
        }
    }
    fun editDrive(drive: Drive? = null, mapOpenFolder: Boolean = false) {
        prompt = Prompt(if (drive == null) t(Label.NewDrive) else t(Label.EditDrive),
            fields = listOf(t(Label.Name) to (drive?.name ?: ""), t(Label.Category) to (drive?.category ?: ""))) { values ->
            val name = values[0].trim()
            val category = values[1].trim()
            val mapping = if (mapOpenFolder) directory?.uri?.toString().orEmpty() else drive?.mapping.orEmpty()
            if (name.isBlank() || (category.isBlank() && mapping.isBlank())) {
                notice = t(Label.Invalid)
            } else {
                runTask { data.saveDrive(Drive(drive?.id ?: UUID.randomUUID().toString(), name, category, mapping, accent)) }
            }
        }
    }
    fun nameAction(label: Label, initial: String = "", action: suspend (String) -> Unit) {
        prompt = Prompt(t(label), fields = listOf(t(Label.Name) to initial)) { value -> runTask(reindex = true) { action(value[0]) } }
    }

    val canGoBack = panel != null || section != Section.Home
    fun goBack() {
        when {
            panel != null -> panel = null
            section == Section.Files && directory != null -> folderPath(tabs[tabIndex].path.dropLast(1))
            else -> section = Section.Home
        }
    }
    BackHandler(canGoBack) { goBack() }

    val dark = theme == "black" || theme == "dark" || (theme == "system" && isSystemInDarkTheme())
    SideEffect {
        WindowCompat.getInsetsController(activity.window, activity.window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    val scheme = if (dark) darkColorScheme(primary = lightAccents[accent], background = if (theme == "black") Color.Black else Color(0xFF101827),
        surface = if (theme == "black") Color.Black else Color(0xFF172135), surfaceContainer = Color(0xFF1D2A40),
        secondaryContainer = Color(0xFF243B5E), onSecondaryContainer = Color(0xFFE3EDFF))
    else lightColorScheme(primary = accents[accent], background = Color(0xFFF3F6FC), surface = Color.White,
        surfaceContainer = Color(0xFFF8FAFF), secondaryContainer = Color(0xFFDCE9FD), onSecondaryContainer = Color(0xFF173259))

    CompositionLocalProvider(LocalLanguage provides lang, LocalLayoutDirection provides if (lang == "en") LayoutDirection.Ltr else LayoutDirection.Rtl) {
        MaterialTheme(colorScheme = scheme) {
            if (!accessPromptSeen && !deviceAccess) {
                Surface(Modifier.fillMaxSize(), color = scheme.background) {
                    AccessWelcome(::requestAccess, { picker.launch(null) }, ::dismissIntro) { code ->
                        lang = code
                        data.preference("language", code, true)
                    }
                }
                Box(Modifier.fillMaxSize().systemBarsPadding(), contentAlignment = Alignment.BottomCenter) {
                    SnackbarHost(snackbar)
                }
            } else {
            Scaffold(
                containerColor = scheme.background,
                snackbarHost = { SnackbarHost(snackbar) },
                topBar = {
                    TopAppBar(
                        title = {
                            Text(if (panel == Panel.Results) resultLabel else panel?.label?.let(t)
                                ?: if (section == Section.Home) "Z Smart Files Pro" else t(section.label),
                                fontWeight = FontWeight.Black)
                        },
                        navigationIcon = {
                            if (panel != null || (section == Section.Files && directory != null))
                                TextButton(onClick = ::goBack) { Text(t(Label.Back)) }
                        },
                        actions = {
                            IconButton(onClick = { panel = Panel.Search }) {
                                Icon(Icons.Default.Search, t(Label.Search))
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = scheme.background)
                    )
                },
                bottomBar = {
                    Column {
                        AudioDock(audio)
                        NavigationBar(containerColor = scheme.surfaceContainer) {
                        val icons = listOf(Icons.Default.Home, Icons.AutoMirrored.Filled.List, Icons.Default.Star, Icons.Default.Settings)
                        Section.entries.forEachIndexed { i, item ->
                            NavigationBarItem(section == item && panel == null, onClick = { section = item; panel = null },
                                icon = { Icon(icons[i], null) }, label = { Text(t(item.label), maxLines = 1) })
                        }
                    }
                    }
                }
            ) { inset ->
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(inset),
                    contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 24.dp, top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (work != null) item {
                        Card {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                                Text(t(Label.Busy))
                                TextButton(onClick = { work?.cancel() }) { Text(t(Label.Cancel)) }
                            }
                        }
                    }
                    when (panel) {
                        Panel.Search -> item { IndexedSearch(data, roots.filter { it.root in grantedUris }, catalogRevision, hidden) { openResult(it) } }
                        Panel.Access -> {
                            item { AccessStatus(deviceAccess, ::requestAccess) }
                            item { Text(t(Label.AccessHelp)); Button(onClick = { picker.launch(null) }) { Text(t(Label.AddFolder)) } }
                            roots.filterNot { storage.isDevice(it.root) }.forEach { root ->
                                item {
                                    ActionCard(root.name, t(Label.Revoke)) {
                                        prompt = Prompt(t(Label.Revoke), root.name) { runTask(reindex = true) {
                                            storage.revoke(root)
                                            data.purgeRoot(root.root)
                                            withContext(Dispatchers.Main) { rootsRefresh++ }
                                        } }
                                    }
                                }
                            }
                        }
                        Panel.Results -> {
                            val chosen = category
                            if (chosen == null) indexedRows(resultRows.filter { it.entry.root in grantedUris }, ::openResult)
                            else {
                                if (categoryRows.isEmpty() && roots.isEmpty()) item { AccessStatus(deviceAccess, ::requestAccess) }
                                if (categoryRows.isNotEmpty()) item {
                                    Text("${categoryRows.size} · " + bytes(context, categoryRows.sumOf { it.entry.bytes.coerceAtLeast(0) }),
                                        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                val mediaEntries = categoryRows.map { it.entry }
                                when {
                                    chosen == Label.Images || chosen == Label.Videos -> mediaGallery(categoryRows, { openFile(it, playlist = mediaEntries) }, { detail = it })
                                    chosen == Label.Audio -> musicRows(categoryRows, audio, { openFile(it, playlist = mediaEntries) }, { detail = it })
                                    else -> indexedRows(categoryRows, ::openResult)
                                }
                            }
                        }
                        Panel.Analyzer -> analysis(index, volumes, data, revision, ::openResult)
                        Panel.Duplicates -> {
                            item { DuplicateShortcut(duplicates?.first, finding, ::openDuplicates) }
                            item {
                                Button(enabled = !finding && visibleIndex.any { !it.entry.folder }, onClick = ::findDuplicates) { Text(t(Label.FindDuplicates)) }
                                if (finding) {
                                    LinearProgressIndicator(Modifier.fillMaxWidth())
                                    TextButton(onClick = { duplicateWork?.cancel() }) { Text(t(Label.Cancel)) }
                                }
                                if (roots.isEmpty()) AccessStatus(deviceAccess, ::requestAccess)
                            }
                            duplicates?.let { (groups, skipped) ->
                                if (skipped > 0) item { Text(t(Label.Skipped).format(skipped)) }
                                groups.forEach { group ->
                                    item { Heading("${group.size} × ${bytes(context, group.first().entry.bytes)}") }
                                    indexedRows(group, ::openResult)
                                }
                                if (groups.isEmpty()) item { EmptyCard(t(Label.NoDuplicates)) }
                            }
                        }
                        Panel.Cleaner -> cleaner(index, ::openResult)
                        Panel.Organizer -> {
                            item { ActionCard(t(Label.Rules), null) { panel = Panel.Rules } }
                            indexedRows(index.filter { it.match.confidence > 0 }.sortedByDescending { it.match.confidence }.take(250), ::openResult, true)
                        }
                        Panel.Rules -> {
                            item { Button(onClick = ::editRule) { Text(t(Label.AddRule)) } }
                            data.rules().forEachIndexed { i, rule ->
                                item { ActionCard(rule.category, rule.keyword + " · " + t(Label.Remove)) {
                                    prompt = Prompt(t(Label.Remove), rule.keyword) { runTask(reindex = true) {
                                    data.saveRules(data.rules().filterIndexed { index, _ -> index != i })
                                    data.reclassify()
                                } }
                                } }
                            }
                        }
                        Panel.Operations -> {
                            val moves = data.moves()
                            if (moves.isEmpty()) item { EmptyCard() }
                            moves.forEach { record ->
                                item {
                                    ActionCard(record.name, t(Label.Undo)) {
                                        prompt = Prompt(t(Label.Undo), record.name) { runTask(reindex = true) { data.undo(record) } }
                                    }
                                }
                            }
                        }
                        Panel.Trash -> item {
                            TrashList(data, revision, onRestore = { record -> runTask(reindex = true) { data.restore(record) } },
                                onAlternate = { record ->
                                    trashToRestore = record
                                    panel = null
                                    section = Section.Files
                                },
                                onDiscard = { record ->
                                    prompt = Prompt(t(Label.Delete), t(Label.DeleteConfirm)) { runTask { data.discard(record) } }
                                })
                        }
                        null -> when (section) {
                            Section.Home -> {
                                item { DashboardSearch { panel = Panel.Search } }
                                item { StorageOverview(volumes) { panel = Panel.Analyzer } }
                                if (!deviceAccess) item { AccessStatus(deviceAccess, ::requestAccess) }
                                item { Heading(t(Label.Categories)); Spacer(Modifier.height(8.dp)); DashboardCategories(categoryStats, ::openCategory) }
                                item { DuplicateShortcut(duplicates?.first, finding, ::openDuplicates) }
                                if (latestFiles.isNotEmpty()) {
                                    item { Heading(t(Label.UpdatedFiles)) }
                                    indexedRows(latestFiles, { row ->
                                        val entry = row.entry
                                        if (entry.kind == Kind.Images || entry.kind == Kind.Videos || entry.kind == Kind.Audio)
                                            openFile(entry, playlist = latestFiles.map { it.entry }.filter { it.kind == entry.kind })
                                        else openResult(row)
                                    })
                                }
                                item { ActionCard(t(Label.Recommendations), null) { panel = Panel.Organizer } }
                                item {
                                    Heading(t(Label.Drives))
                                    TextButton(onClick = { editDrive() }) { Text(t(Label.NewDrive)) }
                                }
                                data.drives().forEach { drive ->
                                    val content = index.filter {
                                        if (drive.mapping.isEmpty()) !it.entry.folder && it.match.category == drive.category
                                        else it.entry.parent?.toString() == drive.mapping
                                    }
                                    val usage = if (drive.mapping.isEmpty()) content.sumOf { it.entry.bytes.coerceAtLeast(0) }
                                        else folderSizes[drive.mapping]
                                    item {
                                        DriveCard(drive, usage, open = {
                                            val mapped = (roots + index.map(Indexed::entry)).firstOrNull { it.uri.toString() == drive.mapping }
                                            if (mapped != null) jump(mapped)
                                            else results(drive.name, content.take(250))
                                        }, edit = { editDrive(drive) }, remove = {
                                            prompt = Prompt(t(Label.Remove), drive.name) { runTask { data.removeDrive(drive.id) } }
                                        })
                                    }
                                }
                                val favorites = index.filter { it.entry.uri.toString() in data.favorites() }
                                val recent = data.recentFiles().mapNotNull { id -> index.firstOrNull { it.entry.uri.toString() == id } }
                                val favoriteRoots = roots.filter { it.uri.toString() in data.favorites() }
                                if (favorites.isNotEmpty() || favoriteRoots.isNotEmpty()) {
                                    item { Heading(t(Label.Favorites)) }
                                    favoriteRoots.forEach { root -> item { EntryCard(root, null, false, { jump(root) }, { active = root }) } }
                                    indexedRows(favorites.take(12), ::openResult)
                                }
                                if (recent.isNotEmpty()) {
                                    item { Heading(t(Label.Recent)) }
                                    indexedRows(recent.take(8), ::openResult)
                                }
                                if (roots.isEmpty()) item { ActionCard(t(Label.AddFolder), t(Label.NoFolders)) { picker.launch(null) } }
                            }
                            Section.Files -> {
                                item {
                                    TabRowControls(tabs.map { it.path.lastOrNull()?.name ?: t(Label.Browse) }, tabIndex,
                                        select = { tabIndex = it; quickFilter = ""; selection = emptySet() },
                                        add = { tabs = tabs + BrowserTab(path = tabs[tabIndex].path); tabIndex = tabs.lastIndex; selection = emptySet() },
                                        close = {
                                            if (tabs.size > 1) {
                                                tabs = tabs.filterIndexed { i, _ -> i != tabIndex }
                                                tabIndex = tabIndex.coerceAtMost(tabs.lastIndex)
                                                selection = emptySet()
                                            }
                                        })
                                }
                                if (directory == null) {
                                    item { Button(onClick = { picker.launch(null) }) { Text(t(Label.AddFolder)) } }
                                    if (roots.isEmpty()) item { EmptyCard(t(Label.NoFolders)) }
                                    roots.forEach { root ->
                                        item { EntryCard(root, t(Label.Browse), false, { folderPath(listOf(root)) }, { active = root }) }
                                    }
                                } else {
                                    val visible = rows.filter { (hidden || !it.name.startsWith(".")) && it.name.contains(quickFilter, ignoreCase = true) }
                                        .sortedWith(compareBy<Entry> { !it.folder }.then(when (sort) {
                                            Label.Size -> compareByDescending { it.bytes }
                                            Label.Date -> compareByDescending { it.modified }
                                            else -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
                                        }))
                                    item {
                                        OutlinedTextField(quickFilter, { quickFilter = it }, label = { Text(t(Label.Search)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            if (directory.supports(Column.FLAG_DIR_SUPPORTS_CREATE)) {
                                                AssistChip(onClick = { nameAction(Label.NewFolder) { storage.create(directory, it, Column.MIME_TYPE_DIR) } }, label = { Text(t(Label.NewFolder)) })
                                                AssistChip(onClick = { nameAction(Label.NewFile) { name ->
                                                    val extension = name.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT)
                                                    val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: "application/octet-stream"
                                                    storage.create(directory, name, mime)
                                                } }, label = { Text(t(Label.NewFile)) })
                                            }
                                            AssistChip(onClick = { grid = !grid; data.preference("browser-grid", grid.toString(), true) }, label = { Text(t(if (grid) Label.ListView else Label.Grid)) })
                                            AssistChip(onClick = { sort = when (sort) { Label.Name -> Label.Date; Label.Date -> Label.Size; else -> Label.Name } }, label = { Text(t(Label.Sort) + " · " + t(sort)) })
                                            AssistChip(onClick = { editDrive(mapOpenFolder = true) }, label = { Text(t(Label.NewDrive)) })
                                            AssistChip(onClick = { selection = visible.map { it.uri.toString() }.toSet() }, label = { Text(t(Label.SelectAll)) })
                                        }
                                    }
                                    val batch = rows.filter { it.uri.toString() in selection && !it.folder }
                                    if (selection.isNotEmpty()) item {
                                        BatchBar(batch.size, clear = { selection = emptySet() },
                                            copy = { move -> transfer = Transfer(batch, move); selection = emptySet(); notice = t(Label.Destination) },
                                            trash = {
                                                prompt = Prompt(t(Label.ToTrash), batch.size.toString()) {
                                                    runTask(reindex = true) { batch.forEach { data.sendToTrash(it) } }
                                                    selection = emptySet()
                                                }
                                            },
                                            rename = { nameAction(Label.BatchRename) { prefix ->
                                                val validated = checkedName(prefix)
                                                batch.forEachIndexed { i, file ->
                                                    val extension = file.name.substringAfterLast('.', "")
                                                    val suffix = if (extension.isBlank()) "" else ".$extension"
                                                    storage.rename(file, "${validated}_${i + 1}$suffix")
                                                }
                                            } })
                                    }
                                    transfer?.let { task ->
                                        item {
                                            Row {
                                                Button(onClick = {
                                                    prompt = Prompt(t(if (task.move) Label.Move else Label.Copy),
                                                        task.entries.joinToString(limit = 5) { it.name } + " → " + directory.name) {
                                                        runTask(reindex = true) { task.entries.forEach { data.transfer(it, directory, task.move) } }
                                                        transfer = null
                                                    }
                                                }) { Text(t(Label.Paste) + " · " + task.entries.size) }
                                                TextButton(onClick = { transfer = null }) { Text(t(Label.Cancel)) }
                                            }
                                        }
                                    }
                                    zipToExtract?.let { (archive, member) ->
                                        item {
                                            Row {
                                                Button(onClick = {
                                                    prompt = Prompt(t(Label.Extract), member + " → " + directory.name) {
                                                        runTask(reindex = true) { extractZipMember(context.cacheDir, storage, archive, member, directory) }
                                                        zipToExtract = null
                                                    }
                                                }) { Text(t(Label.Extract)) }
                                                TextButton(onClick = { zipToExtract = null }) { Text(t(Label.Cancel)) }
                                            }
                                        }
                                    }
                                    trashToRestore?.let { record ->
                                        item {
                                            Row {
                                                Button(onClick = { runTask(reindex = true) { data.restore(record, directory) }; trashToRestore = null }) { Text(t(Label.RestoreHere)) }
                                                TextButton(onClick = { trashToRestore = null }) { Text(t(Label.Cancel)) }
                                            }
                                        }
                                    }
                                    fun click(entry: Entry) {
                                        if (selection.isNotEmpty()) {
                                            val id = entry.uri.toString()
                                            selection = if (id in selection) selection - id else selection + id
                                        } else if (entry.folder) folderPath(tabs[tabIndex].path + entry)
                                        else openFile(entry, playlist = visible.filter { !it.folder && it.kind == entry.kind })
                                    }
                                    if (visible.isEmpty()) item { EmptyCard() }
                                    if (grid) {
                                        items((visible.size + 1) / 2) { i ->
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                visible.subList(i * 2, minOf(i * 2 + 2, visible.size)).forEach { entry ->
                                                    Box(Modifier.weight(1f)) { EntryCard(entry, null, entry.uri.toString() in selection, { click(entry) }, { active = entry }, true) }
                                                }
                                                if (i * 2 + 1 == visible.lastIndex + 1) Spacer(Modifier.weight(1f))
                                            }
                                        }
                                    } else {
                                        items(visible.size, key = { visible[it].uri.toString() }) { i ->
                                            val entry = visible[i]
                                            EntryCard(entry, null, entry.uri.toString() in selection, { click(entry) }, { active = entry })
                                        }
                                    }
                                }
                            }
                            Section.Tools -> {
                                item {
                                    Card {
                                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Heading(t(Label.Organizer))
                                            Text(t(Label.AccessHelp), style = MaterialTheme.typography.bodySmall)
                                            PreferenceControl(Label.DeepScan, Label.FileLibrary, withContent) {
                                                withContent = it
                                                data.preference("deep-scan", it.toString(), true)
                                            }
                                            Button(enabled = roots.isNotEmpty() && !catalogBusy, onClick = ::requestCatalog) {
                                                Text(t(Label.Scan))
                                            }
                                            if (catalogBusy) {
                                                LinearProgressIndicator(Modifier.fillMaxWidth())
                                                Text(t(Label.ScanProgress).format(catalogProgress))
                                                if (manualScanJob != null) TextButton(onClick = { manualScanJob?.cancel() }) {
                                                    Text(t(Label.Cancel))
                                                }
                                            }
                                            scanStatus?.takeUnless { catalogBusy }?.let {
                                                Text(t(Label.ScanProgress).format(it.files))
                                                if (it.inaccessible > 0) Text(t(Label.Skipped).format(it.inaccessible))
                                            }
                                        }
                                    }
                                }
                                listOf(Panel.Analyzer, Panel.Duplicates, Panel.Cleaner, Panel.Organizer).forEach { target ->
                                    item { ActionCard(t(target.label), null) { if (target == Panel.Duplicates) openDuplicates() else panel = target } }
                                }
                            }
                            Section.Menu -> {
                                item { PreferencesGroup(Label.StorageAccess) {
                                    AccessStatus(deviceAccess, ::requestAccess)
                                    TextButton(onClick = { panel = Panel.Access }) { Text(t(Label.Access)) }
                                } }
                                item { PreferencesGroup(Label.Appearance) {
                                    Text(t(Label.Language), fontWeight = FontWeight.SemiBold)
                                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                        listOf("en" to "English", "ps" to "پښتو", "fa" to "دری").forEach { (code, name) ->
                                            FilterChip(lang == code, { lang = code; data.preference("language", code, true) }, label = { Text(name) })
                                        }
                                    }
                                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                                    Text(t(Label.Theme), fontWeight = FontWeight.SemiBold)
                                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                        listOf("system" to Label.System, "light" to Label.Light, "dark" to Label.Dark, "black" to Label.Black).forEach { (id, label) ->
                                            FilterChip(theme == id, { theme = id; data.preference("theme", id, true) }, label = { Text(t(label)) })
                                        }
                                    }
                                    Text(t(Label.Colors), fontWeight = FontWeight.SemiBold)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        accents.forEachIndexed { i, color ->
                                            FilterChip(accent == i, { accent = i; data.preference("accent", i.toString(), true) },
                                                label = { Text((i + 1).toString(), color = if (dark) lightAccents[i] else color) })
                                        }
                                    }
                                } }
                                item { PreferencesGroup(Label.FileLibrary) {
                                    PreferenceControl(Label.Hidden, Label.HiddenHelp, hidden) {
                                        hidden = it; data.preference("hidden", it.toString(), true)
                                    }
                                    HorizontalDivider()
                                    PreferenceControl(Label.Grid, Label.GridHelp, grid) {
                                        grid = it; data.preference("browser-grid", it.toString(), true)
                                    }
                                    HorizontalDivider()
                                    PreferenceControl(Label.AutoScan, Label.AutoScanHelp, autoScan) {
                                        autoScan = it; data.preference("auto-scan", it.toString(), true)
                                        if (it) catalogWake.trySend(Unit)
                                    }
                                    TextButton(enabled = roots.isNotEmpty() && !catalogBusy, onClick = ::requestCatalog) { Text(t(Label.Scan)) }
                                } }
                                listOf(Panel.Trash, Panel.Operations, Panel.Rules).forEach { target ->
                                    item { ActionCard(t(target.label), null) { panel = target } }
                                }
                                item { PreferencesGroup(Label.Privacy) { Text(t(Label.PrivacyText)) } }
                            }
                        }
                    }
                }
            }
            }

            media?.let { (entry, playlist) -> MediaViewer(playlist, entry) { media = null } }
            detail?.let { row ->
                val matchingDrive = data.drives().firstOrNull { it.category.isNotBlank() && it.category.equals(row.match.category, true) }
                val target = matchingDrive?.name ?: row.match.category
                val mappedFolder = matchingDrive?.mapping?.takeIf { it.isNotEmpty() }?.let { mapping ->
                    (roots + index.map(Indexed::entry)).firstOrNull { it.folder && it.uri.toString() == mapping }
                }
                ItemDialog(row.entry, row.path, row.match, target, folderSizes[row.entry.uri.toString()],
                    dismiss = { detail = null }, actions = buildList {
                        if (!row.entry.folder) {
                            add(Label.Open to { detail = null; openFile(row.entry) })
                            if (canPreview(row.entry)) add(Label.Preview to { detail = null; previewEntry = row.entry })
                            add(Label.Share to { detail = null; openFile(row.entry, true) })
                            add(Label.Correct to {
                                detail = null
                                nameAction(Label.Correct, row.match.category) { data.correct(row.entry, checkedName(it)) }
                            })
                            if (mappedFolder != null && row.entry.parent != mappedFolder.uri) add(Label.MoveSuggested to {
                                detail = null
                                prompt = Prompt(t(Label.Move), row.entry.name + " → " + mappedFolder.name) {
                                    runTask(reindex = true) { data.transfer(row.entry, mappedFolder, true) }
                                }
                            })
                            add(Label.Move to {
                                detail = null
                                transfer = Transfer(listOf(row.entry), true)
                                section = Section.Files
                                panel = null
                                notice = t(Label.Destination)
                            })
                            add(Label.ToTrash to {
                                detail = null
                                prompt = Prompt(t(Label.ToTrash), row.entry.name) { runTask(reindex = true) { data.sendToTrash(row.entry) } }
                            })
                        }
                        if (row.empty) add(Label.DeleteEmpty to {
                            detail = null
                            prompt = Prompt(t(Label.DeleteEmpty), row.path) {
                                runTask(reindex = true) {
                                    if (storage.children(row.entry).isNotEmpty()) throw OperationUnsupported()
                                    storage.delete(row.entry)
                                }
                            }
                        })
                    })
            }
            active?.let { entry ->
                ItemDialog(entry, null, null, "", folderSizes[entry.uri.toString()],
                    dismiss = { active = null }, actions = buildList {
                        if (!entry.folder) {
                            add(Label.Open to { active = null; openFile(entry) })
                            if (canPreview(entry)) add(Label.Preview to { active = null; previewEntry = entry })
                            add(Label.Share to { active = null; openFile(entry, true) })
                            add(Label.Copy to { active = null; transfer = Transfer(listOf(entry), false); notice = t(Label.Destination) })
                            add(Label.Move to { active = null; transfer = Transfer(listOf(entry), true); notice = t(Label.Destination) })
                        }
                        add(Label.Favorite to { active = null; runTask { data.toggleFavorite(entry) } })
                        add(Label.Select to { active = null; selection = selection + entry.uri.toString() })
                        if (entry.parent != null && entry.supports(Column.FLAG_SUPPORTS_RENAME)) add(Label.Rename to {
                            active = null
                            nameAction(Label.Rename, entry.name) { storage.rename(entry, it) }
                        })
                        if (entry.parent != null && entry.supports(Column.FLAG_SUPPORTS_DELETE)) {
                            if (!entry.folder) add(Label.ToTrash to {
                                active = null
                                prompt = Prompt(t(Label.ToTrash), entry.name) { runTask(reindex = true) { data.sendToTrash(entry) } }
                            })
                            add(Label.Delete to {
                                active = null
                                prompt = Prompt(t(Label.Delete), t(Label.DeleteConfirm) + "\n" + entry.name) { runTask(reindex = true) { storage.delete(entry) } }
                            })
                        }
                    })
            }
            previewEntry?.let { entry ->
                FilePreview(storage, entry, context.cacheDir, dismiss = { previewEntry = null }) { member ->
                    previewEntry = null
                    zipToExtract = entry to member
                    section = Section.Files
                    panel = null
                    notice = t(Label.Destination)
                }
            }
            prompt?.let { current ->
                key(current) { ActionPrompt(current) { prompt = null } }
            }
        }
    }
}

@Composable
private fun ActionPrompt(prompt: Prompt, dismiss: () -> Unit) {
    val values = remember { mutableStateListOf<String>().apply { addAll(prompt.fields.map { it.second }) } }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(prompt.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (prompt.body.isNotEmpty()) Text(prompt.body)
                prompt.fields.forEachIndexed { i, field ->
                    OutlinedTextField(values[i], { values[i] = it }, label = { Text(field.first) }, singleLine = true)
                }
            }
        },
        confirmButton = { TextButton(onClick = { dismiss(); prompt.submit(values.toList()) }) { Text(l(Label.Confirm)) } },
        dismissButton = { TextButton(onClick = dismiss) { Text(l(Label.Cancel)) } }
    )
}

@Composable
private fun ItemDialog(entry: Entry, path: String?, match: Match?, target: String, size: Long?, dismiss: () -> Unit, actions: List<Pair<Label, () -> Unit>>) {
    val context = LocalContext.current
    AlertDialog(onDismissRequest = dismiss, title = { Text(entry.name) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (path != null) Text(path, style = MaterialTheme.typography.bodySmall)
            Text(l(Label.Size) + " · " + bytes(context, size ?: entry.bytes))
            if (entry.modified > 0) Text(l(Label.Date) + " · " + DateFormat.getDateTimeInstance().format(Date(entry.modified)))
            if (match != null && match.confidence > 0) {
                Text(l(Label.Category) + " · " + match.category)
                Text(l(Label.Suggested) + " · " + target)
                Text(l(Label.Confidence) + " · " + match.confidence + "%")
                if (match.reason.isNotEmpty()) Text(l(Label.Reason) + " · " + match.reason)
            }
            actions.forEach { (label, action) -> TextButton(onClick = action) { Text(l(label)) } }
        }
    }, confirmButton = { TextButton(onClick = dismiss) { Text(l(Label.Back)) } })
}
