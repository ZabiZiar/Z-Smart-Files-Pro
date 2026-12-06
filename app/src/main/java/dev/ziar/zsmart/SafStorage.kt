package dev.ziar.zsmart

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.DocumentsContract as Documents
import android.provider.DocumentsContract.Document as Column
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

data class Entry(
    val root: Uri, val uri: Uri, val parent: Uri?, val name: String,
    val mime: String, val bytes: Long, val modified: Long, val flags: Int
) {
    val folder get() = mime == Column.MIME_TYPE_DIR
    val kind get() = Kind.of(name, mime)
    fun supports(flag: Int) = flags and flag != 0
}

data class Volume(val name: String, val total: Long, val available: Long)
class NameTaken : IOException()
class OperationUnsupported : IOException()
class IntegrityFailure : IOException()
class CopyRetained : IOException()

class SafStorage(private val context: Context) {
    private val shared = SharedStorage(context)
    private val changedFolders = java.util.concurrent.ConcurrentHashMap<Pair<Uri, Uri>, Boolean>()

    fun catalogMedia(root: Entry, path: File, mime: String, size: Long, modified: Long) =
        shared.catalogMedia(root, path, mime, size, modified)

    fun changedFolder(root: Uri, uri: Uri, includeNewFolders: Boolean = false) {
        changedFolders.merge(root to uri, includeNewFolders) { old, new -> old || new }
    }

    fun takeCatalogChanges(): List<Triple<Uri, Uri, Boolean>> = changedFolders.entries.mapNotNull { (key, deep) ->
        if (changedFolders.remove(key, deep)) Triple(key.first, key.second, deep) else null
    }
    fun hasDeviceAccess() = hasSharedAccess(context)
    fun isDevice(uri: Uri) = shared.owns(uri)

    fun indexIdentity(entry: Entry): String {
        if (isDevice(entry.uri)) return entry.uri.pathSegments.single()
        val document = Documents.getDocumentId(entry.uri)
        if (entry.uri.authority == "com.android.externalstorage.documents") {
            shared.identifySaf(document)?.let { return it }
        }
        return entry.uri.authority + ":" + document
    }

    private val resolver: ContentResolver get() = context.contentResolver
    private val columns = arrayOf(
        Column.COLUMN_DOCUMENT_ID, Column.COLUMN_DISPLAY_NAME, Column.COLUMN_MIME_TYPE,
        Column.COLUMN_SIZE, Column.COLUMN_LAST_MODIFIED, Column.COLUMN_FLAGS
    )

    fun addRoot(uri: Uri) {
        val known = resolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }
        if (!known || resolver.persistedUriPermissions.none { it.uri == uri && it.isWritePermission }) {
            try {
                resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            } catch (_: SecurityException) {
                resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }

    fun roots(): List<Entry> = folderGrants() + shared.roots()

    fun folderGrants(): List<Entry> = resolver.persistedUriPermissions.filter { it.isReadPermission && Documents.isTreeUri(it.uri) }
        .mapNotNull { permission ->
            runCatching {
                val tree = permission.uri
                val uri = Documents.buildDocumentUriUsingTree(tree, Documents.getTreeDocumentId(tree))
                entry(tree, uri, null)
            }.getOrNull()
        }

    fun revoke(root: Entry) {
        val permission = resolver.persistedUriPermissions.firstOrNull { it.uri == root.root } ?: return
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
            (if (permission.isWritePermission) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0)
        resolver.releasePersistableUriPermission(root.root, flags)
    }

    fun entry(root: Uri, uri: Uri, parent: Uri?): Entry? =
        if (isDevice(uri)) shared.entry(root, uri, parent) else query(root, uri, parent).firstOrNull()

    fun children(directory: Entry): List<Entry> = children(directory.root, directory.uri)

    fun children(root: Uri, directory: Uri): List<Entry> {
        if (isDevice(directory)) return shared.children(root, directory)
        val uri = Documents.buildChildDocumentsUriUsingTree(root, Documents.getDocumentId(directory))
        return query(root, uri, directory)
    }

    private fun query(root: Uri, queryUri: Uri, parent: Uri?): List<Entry> =
        resolver.query(queryUri, columns, null, null, null)?.use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val id = cursor.getString(0) ?: continue
                    add(Entry(root, Documents.buildDocumentUriUsingTree(root, id), parent,
                        cursor.getString(1) ?: id, cursor.getString(2) ?: "application/octet-stream",
                        if (cursor.isNull(3)) -1 else cursor.getLong(3), cursor.getLong(4), cursor.getInt(5)))
                }
            }
        } ?: throw IOException()

    fun input(entry: Entry): InputStream = resolver.openInputStream(entry.uri) ?: throw IOException()

    fun volumes(): List<Volume> {
        val manager = context.getSystemService(StorageManager::class.java)
        return context.getExternalFilesDirs(null).filterNotNull().mapNotNull { path ->
            runCatching {
                val storageVolume = manager.getStorageVolume(path)
                val stats = StatFs(path.absolutePath)
                Volume(storageVolume?.getDescription(context) ?: path.name, stats.totalBytes, stats.availableBytes)
            }.getOrNull()
        }.ifEmpty {
            val stats = StatFs(context.filesDir.absolutePath)
            listOf(Volume(if (Build.VERSION.SDK_INT >= 30) manager.primaryStorageVolume.getDescription(context) else "Internal", stats.totalBytes, stats.availableBytes))
        }
    }

    fun create(parent: Entry, rawName: String, mime: String): Uri {
        val name = checkedName(rawName)
        if (!parent.supports(Column.FLAG_DIR_SUPPORTS_CREATE)) throw OperationUnsupported()
        if (children(parent).any { it.name.equals(name, ignoreCase = true) }) throw NameTaken()
        val created = if (isDevice(parent.uri)) shared.create(parent, name, mime)
        else Documents.createDocument(resolver, parent.uri, mime, name) ?: throw IOException()
        changedFolder(parent.root, parent.uri)
        return created
    }

    fun rename(entry: Entry, rawName: String): Entry {
        val name = checkedName(rawName)
        if (entry.name == name) return entry
        val parent = entry.parent ?: throw OperationUnsupported()
        if (!entry.supports(Column.FLAG_SUPPORTS_RENAME)) throw OperationUnsupported()
        if (children(entry.root, parent).any { it.uri != entry.uri && it.name.equals(name, ignoreCase = true) }) throw NameTaken()
        val renamed = if (isDevice(entry.uri)) shared.rename(entry, name)
        else entry.copy(uri = Documents.renameDocument(resolver, entry.uri, name) ?: throw IOException(), name = name)
        changedFolder(entry.root, parent, includeNewFolders = entry.folder)
        return renamed
    }

    fun delete(entry: Entry) {
        val parent = entry.parent ?: throw OperationUnsupported()
        if (!entry.supports(Column.FLAG_SUPPORTS_DELETE)) throw OperationUnsupported()
        if (!removeDocument(entry.uri)) throw IOException()
        changedFolder(entry.root, parent)
    }

    private fun removeDocument(uri: Uri) =
        if (isDevice(uri)) shared.delete(uri) else Documents.deleteDocument(resolver, uri)

    suspend fun copy(entry: Entry, destination: Entry, move: Boolean, beforeDelete: (Uri) -> Unit = {}) {
        if (entry.folder || entry.parent == null) throw OperationUnsupported()
        if (move && !entry.supports(Column.FLAG_SUPPORTS_DELETE)) throw OperationUnsupported()
        val job = currentCoroutineContext()
        val check = { job.ensureActive() }
        val target = writeVerified(destination, entry.name, entry.mime, { input(entry) }, check)
        if (move) {
            try {
                check()
                verifySame(entry, target, check)
                beforeDelete(target)
                delete(entry)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                throw CopyRetained().apply { initCause(e) }
            }
        }
    }

    fun verifySame(source: Entry, target: Uri, check: () -> Unit) {
        val original = input(source).use { digest(it, check = check) }
        val copy = resolver.openInputStream(target)?.use { digest(it, check = check) } ?: throw IOException()
        if (!original.contentEquals(copy)) throw IntegrityFailure()
    }

    fun writeVerified(parent: Entry, name: String, mime: String, source: () -> InputStream, check: () -> Unit): Uri {
        val target = create(parent, name, mime)
        try {
            val stream = if (isDevice(target)) shared.file(target).outputStream() else resolver.openOutputStream(target, "w")
            val expected = stream?.use { output ->
                source().use { input -> digest(input, output, check) }
            } ?: throw IOException()
            val actual = resolver.openInputStream(target)?.use { digest(it, check = check) } ?: throw IOException()
            if (!expected.contentEquals(actual)) throw IntegrityFailure()
            if (isDevice(target)) shared.notifyMedia(shared.file(target))
            return target
        } catch (failure: Exception) {
            if (!runCatching { removeDocument(target) }.getOrDefault(false)) {
                throw CopyRetained().apply { initCause(failure) }
            }
            throw failure
        }
    }

    fun stage(entry: Entry, destination: File, check: () -> Unit) {
        val expected = java.io.FileOutputStream(destination).use { out ->
            val hash = input(entry).use { digest(it, out, check) }
            out.fd.sync()
            hash
        }
        if (!expected.contentEquals(destination.inputStream().use { digest(it, check = check) })) throw IntegrityFailure()
    }
}
