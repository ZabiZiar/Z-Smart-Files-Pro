package dev.ziar.zsmart

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri
import android.provider.DocumentsContract
import android.util.AtomicFile
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONArray
import org.json.JSONObject

data class Indexed(val entry: Entry, val path: String, val match: Match, val empty: Boolean)
data class ScanReport(val files: Int, val inaccessible: Int)
data class Drive(val id: String, val name: String, val category: String, val mapping: String, val color: Int)
data class MoveRecord(val id: String, val root: Uri, val parent: Uri, val name: String, val targetRoot: Uri,
    val targetParent: Uri, val target: Uri, val date: Long)
data class TrashRecord(val id: String, val root: Uri, val parent: Uri, val name: String, val mime: String, val date: Long)
data class SearchFilter(val category: String = "", val extension: String = "", val minimumBytes: Long = 0, val root: String = "", val after: Long = 0)

class LibraryData(context: Context, private val storage: SafStorage) : SQLiteOpenHelper(context, "local-index.db", null, 2) {
    private val mediaCatalog = MediaCatalog(context, storage)
    private val prefs = context.getSharedPreferences("library", Context.MODE_PRIVATE)
    private val bin = File(context.noBackupFilesDir, "trash")

    init {
        setWriteAheadLoggingEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE files (id TEXT PRIMARY KEY, root TEXT NOT NULL, uri TEXT NOT NULL, parent TEXT, name TEXT NOT NULL, mime TEXT NOT NULL, size INTEGER NOT NULL, modified INTEGER NOT NULL, flags INTEGER NOT NULL, path TEXT NOT NULL, category TEXT NOT NULL, score INTEGER NOT NULL, reason TEXT NOT NULL, empty INTEGER NOT NULL, ext TEXT NOT NULL)")
        db.execSQL("CREATE VIRTUAL TABLE words USING fts4(id, text, tokenize=unicode61)")
        db.execSQL("CREATE INDEX files_category ON files(category)")
        db.execSQL("CREATE INDEX files_root ON files(root)")
        db.execSQL("CREATE TABLE corrections (id TEXT PRIMARY KEY, category TEXT NOT NULL)")
        db.execSQL("CREATE TABLE history (date INTEGER NOT NULL, bytes INTEGER NOT NULL)")
        createCatalogTables(db)
    }

    private fun createCatalogTables(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE catalog_roots (root TEXT PRIMARY KEY)")
        db.execSQL("CREATE TABLE media_versions (volume TEXT PRIMARY KEY, token TEXT NOT NULL)")
        db.execSQL("CREATE TABLE media_files (volume TEXT NOT NULL, uri TEXT NOT NULL, PRIMARY KEY(volume, uri))")
        db.execSQL("CREATE INDEX files_parent ON files(root,parent)")
        db.execSQL("CREATE INDEX files_uri ON files(uri)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            createCatalogTables(db)
            db.execSQL("INSERT INTO catalog_roots SELECT DISTINCT root FROM files")
        }
    }

    fun initializedRoots(): Set<String> = readableDatabase.rawQuery("SELECT root FROM catalog_roots", null).use { cursor ->
        buildSet { while (cursor.moveToNext()) add(cursor.getString(0)) }
    }

    private fun markInitialized(db: SQLiteDatabase, root: String) {
        db.execSQL("INSERT OR IGNORE INTO catalog_roots VALUES (?)", arrayOf(root))
    }

    suspend fun syncSystemCatalog(roots: List<Entry>): Boolean {
        val db = writableDatabase
        val tokens = db.rawQuery("SELECT volume, token FROM media_versions", null).use { cursor ->
            buildMap { while (cursor.moveToNext()) put(cursor.getString(0), cursor.getString(1)) }
        }
        val snapshots = mediaCatalog.changes(roots, tokens)
        if (snapshots.isEmpty()) return false
        val job = currentCoroutineContext()
        val rules = rules()
        val corrections = corrections(db)
        val activeRoots = roots.mapTo(hashSetOf(), Entry::root)
        val catalog = db.rawQuery("SELECT * FROM files", null).use { cursor ->
            buildMap { while (cursor.moveToNext()) put(cursor.getString(2), cursor.indexed()) }
        }
        var changed = false
        snapshots.forEach { snapshot ->
            val fresh = snapshot.rows.mapTo(hashSetOf()) { it.entry.uri.toString() }
            db.beginTransaction()
            try {
                val known = db.rawQuery("SELECT uri FROM media_files WHERE volume=?", arrayOf(snapshot.volume)).use { cursor ->
                    buildSet { while (cursor.moveToNext()) add(cursor.getString(0)) }
                }
                (known - fresh).forEach { uri ->
                    job.ensureActive()
                    val cached = catalog[uri]
                    if (cached != null && cached.entry.root in activeRoots &&
                        runCatching { storage.entry(cached.entry.root, cached.entry.uri, cached.entry.parent) == null }.getOrDefault(false)) {
                        removeCatalogEntry(db, id(cached.entry))
                        changed = true
                    }
                    db.delete("media_files", "volume=? AND uri=?", arrayOf(snapshot.volume, uri))
                }
                db.compileStatement("INSERT INTO media_files VALUES (?,?)").use { tracked ->
                    snapshot.rows.forEach { row ->
                        job.ensureActive()
                        val item = row.entry
                        val uri = item.uri.toString()
                        val cached = catalog[uri]
                        if (cached == null || cached.entry.bytes != item.bytes ||
                            cached.entry.modified / 1000 != item.modified / 1000 || cached.path != row.path) {
                            writeCatalogEntry(db, item, row.path, false, "", rules, corrections)
                            changed = true
                        }
                        if (uri !in known) {
                            tracked.bindString(1, snapshot.volume)
                            tracked.bindString(2, uri)
                            tracked.executeInsert()
                        }
                    }
                }
                db.execSQL("INSERT OR REPLACE INTO media_versions VALUES (?,?)", arrayOf(snapshot.volume, snapshot.token))
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
        return changed
    }

    suspend fun reconcileFolder(root: Entry, folder: Uri, includeNewFolders: Boolean): Boolean {
        val job = currentCoroutineContext()
        val db = writableDatabase
        val rules = rules()
        val corrected = corrections(db)
        val knownPath = db.rawQuery("SELECT path FROM files WHERE root=? AND uri=?", arrayOf(root.root.toString(), folder.toString())).use {
            if (it.moveToFirst()) it.getString(0) else null
        }
        val path = knownPath ?: if (folder == root.uri) root.name else if (storage.isDevice(folder)) {
            root.name + "/" + folder.pathSegments.single().removePrefix(root.uri.pathSegments.single() + "/")
        } else return false // Visiting deep provider folders before their initial catalog completes is safe.
        var changed = false
        val pending = ArrayDeque<Pair<Uri, String>>()
        pending.add(folder to path)
        db.beginTransaction()
        try {
            while (pending.isNotEmpty()) {
                job.ensureActive()
                val (parent, parentPath) = pending.removeFirst()
                val children = storage.children(root.root, parent)
                val prior = db.rawQuery("SELECT * FROM files WHERE root=? AND parent=?", arrayOf(root.root.toString(), parent.toString())).use { cursor ->
                    buildMap { while (cursor.moveToNext()) put(cursor.getString(2), cursor.indexed()) }
                }
                val fresh = children.mapTo(hashSetOf()) { it.uri.toString() }
                prior.values.filter { it.entry.uri.toString() !in fresh }.forEach { before ->
                    if (before.entry.folder) removeCatalogFolder(db, before.entry)
                    else removeCatalogEntry(db, id(before.entry))
                    changed = true
                }
                children.forEach { item ->
                    job.ensureActive()
                    val before = prior[item.uri.toString()]
                    val childPath = "$parentPath/${item.name}"
                    if (before == null || before.entry != item || before.path != childPath) {
                        writeCatalogEntry(db, item, childPath, before?.empty ?: false, "", rules, corrected)
                        changed = true
                    }
                    if (item.folder && before == null && includeNewFolders) pending.add(item.uri to childPath)
                }
                if (db.update("files", ContentValues().apply { put("empty", if (children.isEmpty()) 1 else 0) },
                        "root=? AND uri=? AND empty<>?", arrayOf(root.root.toString(), parent.toString(), if (children.isEmpty()) "1" else "0")) > 0) changed = true
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return changed
    }

    private fun removeCatalogEntry(db: SQLiteDatabase, id: String) {
        db.delete("words", "id=?", arrayOf(id))
        db.delete("files", "id=?", arrayOf(id))
    }

    private fun removeCatalogFolder(db: SQLiteDatabase, entry: Entry) {
        val selection = "WITH RECURSIVE descendants(uri) AS (SELECT ? UNION SELECT files.uri FROM files JOIN descendants ON files.parent=descendants.uri WHERE files.root=?)"
        val args = arrayOf(entry.uri.toString(), entry.root.toString(), entry.root.toString())
        db.execSQL("$selection DELETE FROM words WHERE id IN (SELECT id FROM files WHERE root=? AND uri IN descendants)", args)
        db.execSQL("$selection DELETE FROM files WHERE root=? AND uri IN descendants", args)
    }

    private fun corrections(db: SQLiteDatabase): Map<String, String> =
        db.rawQuery("SELECT id,category FROM corrections", null).use { cursor ->
            buildMap { while (cursor.moveToNext()) put(cursor.getString(0), cursor.getString(1)) }
        }

    private fun writeCatalogEntry(db: SQLiteDatabase, item: Entry, path: String, empty: Boolean, content: String,
        rules: List<Rule>, corrected: Map<String, String>) {
        val documentId = id(item)
        val match = corrected[documentId]?.let { Match(it, 100, "") }
            ?: if (item.folder) Match("", 0, "") else Organizer.classify(item.name, path, item.mime, content, rules)
        db.replaceOrThrow("files", null, ContentValues().apply {
            put("id", documentId); put("root", item.root.toString()); put("uri", item.uri.toString())
            put("parent", item.parent?.toString()); put("name", item.name); put("mime", item.mime)
            put("size", item.bytes); put("modified", item.modified); put("flags", item.flags)
            put("path", path); put("category", match.category); put("score", match.confidence)
            put("reason", match.reason); put("empty", if (empty) 1 else 0)
            put("ext", item.name.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT))
        })
        db.delete("words", "id=?", arrayOf(documentId))
        if (!item.folder) db.execSQL("INSERT INTO words(id,text) VALUES(?,?)",
            arrayOf(documentId, Organizer.normalize("${item.name} $path $content")))
    }

    fun preference(key: String, fallback: String) = prefs.getString(key, fallback) ?: fallback
    fun preference(key: String, value: String, save: Boolean) {
        if (save) prefs.edit().putString(key, value).apply()
    }

    fun rules(): List<Rule> = array("rules").map { Rule(it.getString("category"), it.getString("keyword")) }
    fun saveRules(rules: List<Rule>) = put("rules", rules.map { JSONObject().put("category", it.category).put("keyword", it.keyword) })

    fun drives(): List<Drive> = array("drives").map {
        Drive(it.getString("id"), it.getString("name"), it.getString("category"), it.getString("mapping"), it.optInt("color"))
    }

    fun saveDrive(drive: Drive) = put("drives", (drives().filterNot { it.id == drive.id } + drive).map(::driveJson))
    fun removeDrive(id: String) = put("drives", drives().filterNot { it.id == id }.map(::driveJson))
    private fun driveJson(drive: Drive) = JSONObject().put("id", drive.id).put("name", drive.name)
        .put("category", drive.category).put("mapping", drive.mapping).put("color", drive.color)

    fun favorites(): Set<String> = prefs.getStringSet("favorites", emptySet()).orEmpty().toSet()
    fun toggleFavorite(entry: Entry) {
        val old = favorites()
        val uri = entry.uri.toString()
        prefs.edit().putStringSet("favorites", if (uri in old) old - uri else old + uri).apply()
    }

    fun recentSearches(): List<String> = array("search").map { it.getString("query") }
    fun rememberSearch(query: String) = put("search", (listOf(query) + recentSearches()).distinct().take(12).map { JSONObject().put("query", it) })
    fun recordOpen(entry: Entry) = put("recent", (listOf(entry.uri.toString()) + recentFiles()).distinct().take(30).map { JSONObject().put("uri", it) })
    fun recentFiles(): List<String> = array("recent").map { it.getString("uri") }
    private fun array(key: String): List<JSONObject> {
        val value = JSONArray(preference(key, "[]"))
        return List(value.length()) { value.getJSONObject(it) }
    }
    private fun put(key: String, records: List<JSONObject>) = preference(key, JSONArray(records).toString(), true)

    private fun id(entry: Entry): String = if (storage.isDevice(entry.uri)) entry.uri.toString()
        else entry.uri.authority + ":" + DocumentsContract.getDocumentId(entry.uri)
    suspend fun reclassify() {
        val job = currentCoroutineContext()
        val db = writableDatabase
        val newRules = rules()
        db.beginTransaction()
        try {
            db.rawQuery("""
                SELECT files.id, files.name, files.path, files.mime, words.text
                FROM files JOIN words ON files.id = words.id
                WHERE files.id NOT IN (SELECT id FROM corrections)
            """.trimIndent(), null).use { cursor ->
                while (cursor.moveToNext()) {
                    job.ensureActive()
                    val match = Organizer.classify(cursor.getString(1), cursor.getString(2), cursor.getString(3),
                        cursor.getString(4), newRules)
                    db.execSQL("UPDATE files SET category=?, score=?, reason=? WHERE id=?",
                        arrayOf(match.category, match.confidence, match.reason, cursor.getString(0)))
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }
    fun correct(entry: Entry, category: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.replaceOrThrow("corrections", null, ContentValues().apply { put("id", id(entry)); put("category", category) })
            db.execSQL("UPDATE files SET category=?, score=100, reason='' WHERE id=?", arrayOf(category, id(entry)))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    suspend fun scan(roots: List<Entry>, withContent: Boolean, progress: (Int) -> Unit): ScanReport {
        val job = currentCoroutineContext()
        val db = writableDatabase
        val rules = rules()
        val corrected = corrections(db)
        val visited = HashSet<String>()
        val pending = ArrayDeque<Pair<Entry, String>>()
        roots.reversed().forEach { pending.addLast(it to it.name) }
        var count = 0
        var inaccessible = 0
        val unavailableRoots = hashSetOf<String>()
        db.beginTransaction()
        try {
            roots.forEach { root ->
                val key = root.root.toString()
                db.execSQL("DELETE FROM words WHERE id IN (SELECT id FROM files WHERE root=?)", arrayOf(key))
                db.delete("files", "root=?", arrayOf(key))
            }
            while (pending.isNotEmpty()) {
                job.ensureActive()
                val (item, path) = pending.removeLast()
                if (!visited.add(storage.indexIdentity(item))) continue
                val children = if (item.folder) try {
                    storage.children(item)
                } catch (_: IOException) {
                    inaccessible++
                    if (item.parent == null) unavailableRoots.add(item.root.toString())
                    null
                } catch (_: SecurityException) {
                    inaccessible++
                    if (item.parent == null) unavailableRoots.add(item.root.toString())
                    null
                } else null
                children?.asReversed()?.forEach { pending.addLast(it to "$path/${it.name}") }
                if (item.parent == null) continue
                val content = if (withContent && !item.folder) try {
                    documentText(item.name, { storage.input(item) }) { job.ensureActive() }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    inaccessible++
                    ""
                } else ""
                writeCatalogEntry(db, item, path, children?.isEmpty() == true, content, rules, corrected)
                if (!item.folder) {
                    count++
                    if (count % 256 == 0) progress(count)
                }
            }
            // A failed provider root should not replace the previously usable catalog.
            if (unavailableRoots.isNotEmpty()) return ScanReport(count, inaccessible)
            roots.forEach { markInitialized(db, it.root.toString()) }
            if (roots.isNotEmpty() && inaccessible == 0) {
                val used = db.rawQuery("SELECT COALESCE(SUM(size),0) FROM files WHERE size>=0", null).use { cursor ->
                    if (cursor.moveToFirst()) cursor.getLong(0) else 0L
                }
                db.execSQL("INSERT INTO history VALUES(?,?)", arrayOf(System.currentTimeMillis(), used))
                db.execSQL("DELETE FROM history WHERE rowid NOT IN (SELECT rowid FROM history ORDER BY date DESC LIMIT 60)")
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return ScanReport(count, inaccessible)
    }

    fun purgeRoot(root: Uri) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.execSQL("DELETE FROM words WHERE id IN (SELECT id FROM files WHERE root=?)", arrayOf(root.toString()))
            db.delete("files", "root=?", arrayOf(root.toString()))
            db.delete("catalog_roots", "root=?", arrayOf(root.toString()))
            db.delete("history", null, null)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun Cursor.indexed(): Indexed = Indexed(
        Entry(Uri.parse(getString(1)), Uri.parse(getString(2)), getString(3)?.let(Uri::parse),
            getString(4), getString(5), getLong(6), getLong(7), getInt(8)),
        getString(9), Match(getString(10), getInt(11), getString(12)), getInt(13) == 1
    )

    fun search(query: String, filter: SearchFilter = SearchFilter(), latest: Boolean = false, limit: Int = 250,
        allowedRoots: List<String>? = null, showHidden: Boolean = true): List<Indexed> {
        if (allowedRoots?.isEmpty() == true) return emptyList()
        val terms = Regex("[\\p{L}\\p{N}]+").findAll(Organizer.normalize(query)).take(8).map { it.value }.toList()
        if (query.isNotBlank() && terms.isEmpty()) return emptyList()
        val args = mutableListOf<String>()
        val restrictions = mutableListOf<String>()
        fun where(condition: String, value: String) {
            restrictions.add(condition)
            args.add(value)
        }
        if (terms.isNotEmpty()) where("id IN (SELECT id FROM words WHERE words MATCH ?)", terms.joinToString(" ") { "\"$it*\"" })
        if (filter.category.isNotBlank()) where("category=?", filter.category)
        if (filter.extension.isNotBlank()) where("ext=?", filter.extension.trimStart('.').lowercase(java.util.Locale.ROOT))
        if (filter.minimumBytes > 0) where("size>=?", filter.minimumBytes.toString())
        if (filter.root.isNotBlank()) where("root=?", filter.root)
        if (filter.after > 0) where("modified>=?", filter.after.toString())
        if (allowedRoots != null) {
            restrictions.add("root IN (${allowedRoots.joinToString(",") { "?" }})")
            args.addAll(allowedRoots)
        }
        if (!showHidden) restrictions.add("path NOT LIKE '.%' AND path NOT LIKE '%/.%'")
        val selection = if (restrictions.isEmpty()) "" else restrictions.joinToString(" AND ", "WHERE ")
        val order = if (latest) "modified DESC" else "name COLLATE NOCASE"
        return readableDatabase.rawQuery("SELECT * FROM files $selection ORDER BY $order LIMIT ?", (args + limit.toString()).toTypedArray())
            .use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.indexed()) } }
    }

    fun all(): List<Indexed> = search("", limit = -1)
    fun largest(): List<Indexed> = readableDatabase.rawQuery("SELECT * FROM files WHERE size>=0 ORDER BY size DESC LIMIT 40", null)
        .use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.indexed()) } }
    fun history(): List<Pair<Long, Long>> = readableDatabase.rawQuery("SELECT date,bytes FROM history ORDER BY date DESC LIMIT 7", null)
        .use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.getLong(0) to cursor.getLong(1)) } }

    suspend fun duplicates(allowedRoots: List<String>, progress: (Int) -> Unit): Pair<List<List<Indexed>>, Int> {
        val job = currentCoroutineContext()
        var skipped = 0
        var examined = 0
        fun fingerprint(file: Indexed, full: Boolean): String? {
            return try {
                storage.input(file.entry).use { input ->
                    val source = if (full) input else input.readNBytesCompat(64 * 1024).inputStream()
                    digest(source) { job.ensureActive() }.joinToString("") { "%02x".format(it.toInt() and 255) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                skipped++
                null
            }
        }
        val groups = search("", limit = -1, allowedRoots = allowedRoots)
            .filter { !it.entry.folder && it.entry.bytes >= 0 }.groupBy { it.entry.bytes }
        val duplicates = buildList {
            groups.values.filter { it.size > 1 }.forEach { group ->
                job.ensureActive()
                val candidates = group.mapNotNull { file -> fingerprint(file, false)?.let { it to file } }
                    .groupBy({ it.first }, { it.second })
                candidates.values.filter { it.size > 1 }.forEach { matches ->
                    val exact = matches.mapNotNull { file ->
                        progress(++examined)
                        fingerprint(file, true)?.let { it to file }
                    }.groupBy({ it.first }, { it.second }).values
                    addAll(exact.filter { it.size > 1 })
                }
            }
        }
        return duplicates to skipped
    }

    fun moves(): List<MoveRecord> = array("moves").map { json ->
        MoveRecord(json.getString("id"), Uri.parse(json.getString("root")), Uri.parse(json.getString("parent")),
            json.getString("name"), Uri.parse(json.getString("targetRoot")), Uri.parse(json.getString("targetParent")),
            Uri.parse(json.getString("target")), json.getLong("date"))
    }

    private fun saveMoves(records: List<MoveRecord>) {
        val json = JSONArray(records.map {
            JSONObject().put("id", it.id).put("root", it.root.toString()).put("parent", it.parent.toString())
                .put("name", it.name).put("targetRoot", it.targetRoot.toString())
                .put("targetParent", it.targetParent.toString()).put("target", it.target.toString()).put("date", it.date)
        })
        if (!prefs.edit().putString("moves", json.toString()).commit()) throw IOException()
    }

    suspend fun transfer(entry: Entry, destination: Entry, move: Boolean) {
        val sourceParent = entry.parent ?: throw OperationUnsupported()
        storage.copy(entry, destination, move) { target ->
            saveMoves((listOf(MoveRecord(UUID.randomUUID().toString(), entry.root, sourceParent, entry.name,
                destination.root, destination.uri, target, System.currentTimeMillis())) + moves()).take(100))
        }
    }

    suspend fun undo(record: MoveRecord) {
        val originalParent = storage.entry(record.root, record.parent, null) ?: throw IOException()
        val moved = storage.entry(record.targetRoot, record.target, record.targetParent) ?: throw IOException()
        val job = currentCoroutineContext()
        val check = { job.ensureActive() }
        val restored = storage.writeVerified(originalParent, record.name, moved.mime, { storage.input(moved) }, check)
        try {
            storage.verifySame(moved, restored, check)
            storage.delete(moved)
        } catch (failure: Exception) {
            throw CopyRetained().apply { initCause(failure) }
        }
        saveMoves(moves().filterNot { it.id == record.id })
    }

    fun trash(): List<TrashRecord> = bin.listFiles().orEmpty().mapNotNull { dir ->
        runCatching {
            val raw = AtomicFile(File(dir, "entry.json")).readFully().toString(Charsets.UTF_8)
            val json = JSONObject(raw)
            if (!File(dir, "payload").isFile) return@runCatching null
            TrashRecord(dir.name, Uri.parse(json.getString("root")), Uri.parse(json.getString("parent")),
                json.getString("name"), json.getString("mime"), json.getLong("date"))
        }.getOrNull()
    }.sortedByDescending { it.date }

    suspend fun sendToTrash(entry: Entry) {
        val parent = entry.parent
        if (entry.folder || parent == null || !entry.supports(DocumentsContract.Document.FLAG_SUPPORTS_DELETE)) throw OperationUnsupported()
        val job = currentCoroutineContext()
        val dir = File(bin, UUID.randomUUID().toString())
        if (!dir.mkdirs()) throw IOException()
        val meta = AtomicFile(File(dir, "entry.json"))
        try {
            storage.stage(entry, File(dir, "payload")) { job.ensureActive() }
            val info = JSONObject().put("root", entry.root.toString()).put("parent", parent.toString())
                .put("name", entry.name).put("mime", entry.mime).put("date", System.currentTimeMillis())
            val out = meta.startWrite()
            try {
                out.write(info.toString().toByteArray(Charsets.UTF_8))
                meta.finishWrite(out)
            } catch (failure: Exception) {
                meta.failWrite(out)
                throw failure
            }
        } catch (failure: Exception) {
            dir.deleteRecursively()
            throw failure
        }
        job.ensureActive()
        try {
            val original = storage.input(entry).use { digest(it) { job.ensureActive() } }
            val copy = File(dir, "payload").inputStream().use { digest(it) { job.ensureActive() } }
            if (!original.contentEquals(copy)) throw IntegrityFailure()
            storage.delete(entry)
        } catch (failure: Exception) {
            throw CopyRetained().apply { initCause(failure) }
        }
    }

    suspend fun restore(record: TrashRecord, alternate: Entry? = null) {
        val job = currentCoroutineContext()
        val dir = File(bin, record.id)
        val destination = alternate ?: storage.entry(record.root, record.parent, null) ?: throw IOException()
        storage.writeVerified(destination, record.name, record.mime, { File(dir, "payload").inputStream() }) { job.ensureActive() }
        if (!dir.deleteRecursively()) throw CopyRetained()
    }

    fun discard(record: TrashRecord) {
        if (!File(bin, record.id).deleteRecursively()) throw IOException()
    }
}
