package dev.ziar.zsmart

import android.Manifest
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.os.storage.StorageManager
import android.provider.DocumentsContract.Document as Column
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.file.Files
import java.util.Locale

internal fun hasSharedAccess(context: Context): Boolean =
    if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
    else context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

internal class SharedStorage(private val context: Context) {
    private val authority = context.packageName + ".shared"
    private val manager = context.getSystemService(StorageManager::class.java)

    fun owns(uri: Uri) = uri.scheme == "content" && uri.authority == authority

    @Suppress("DEPRECATION")
    private fun mounts(): List<Pair<File, String>> {
        if (!hasSharedAccess(context)) return emptyList()
        return if (Build.VERSION.SDK_INT >= 30) {
            manager.storageVolumes.filter { it.state == Environment.MEDIA_MOUNTED || it.state == Environment.MEDIA_MOUNTED_READ_ONLY }
                .mapNotNull { volume -> volume.directory?.let { it.canonicalFile to volume.getDescription(context) } }
        } else {
            val primary = primaryDirectory()
            val removable = context.getExternalFilesDirs(null).filterNotNull().mapNotNull { appFiles ->
                val volume = manager.getStorageVolume(appFiles)
                val root = appFiles.parentFile?.parentFile?.parentFile?.parentFile
                if (volume?.isRemovable == true && root != null) root.canonicalFile to volume.getDescription(context) else null
            }
            listOf(primary to manager.primaryStorageVolume.getDescription(context)) + removable
        }
    }

    fun roots(): List<Entry> = mounts().distinctBy { it.first }.mapNotNull { (dir, name) ->
        if (dir.isDirectory && dir.canRead()) entry(dir, dir, null).copy(name = name) else null
    }

    fun file(uri: Uri): File {
        if (!owns(uri) || uri.pathSegments.size != 1) throw FileNotFoundException()
        val raw = File(uri.pathSegments.single())
        val canonical = raw.canonicalFile
        if (!raw.isAbsolute || canonical != raw || mounts().none { (base, _) -> allowedSharedPath(base.path, canonical.path) }) {
            throw FileNotFoundException()
        }
        return canonical
    }

    fun uri(file: File): Uri = Uri.Builder().scheme("content").authority(authority).appendPath(file.absolutePath).build()

    fun identifySaf(id: String): String? {
        val volume = id.substringBefore(':', "")
        val relative = id.substringAfter(':', "")
        val dir = mounts().firstOrNull { (base, _) ->
            if (volume.equals("primary", true)) base == primaryDirectory()
            else base.name.equals(volume, true)
        }?.first ?: return null
        val file = File(dir, relative).canonicalFile
        return file.path.takeIf { allowedSharedPath(dir.path, it) }
    }

    @Suppress("DEPRECATION")
    private fun primaryDirectory(): File = Environment.getExternalStorageDirectory().canonicalFile

    fun entry(root: Uri, uri: Uri, parent: Uri?): Entry? {
        val target = file(uri)
        return if (target.exists()) entry(file(root), target, parent) else null
    }

    fun children(root: Uri, uri: Uri): List<Entry> {
        val dir = file(uri)
        val base = file(root)
        return (dir.listFiles() ?: throw IOException()).mapNotNull { child ->
            if (!allowedSharedPath(base.path, child.absolutePath) || Files.isSymbolicLink(child.toPath())) null
            else if (child.isFile || child.isDirectory) entry(base, child, uri)
            else null
        }
    }

    private fun entry(base: File, file: File, parent: Uri?): Entry {
        val folder = file.isDirectory
        val writable = file.parentFile?.canWrite() == true &&
            !(file.parentFile == base && file.name.equals("Android", true))
        val flags = (if (folder && file.canWrite()) Column.FLAG_DIR_SUPPORTS_CREATE else 0) or
            (if (parent != null && writable) Column.FLAG_SUPPORTS_DELETE or Column.FLAG_SUPPORTS_RENAME else 0)
        return Entry(uri(base), uri(file), parent, file.name, if (folder) Column.MIME_TYPE_DIR else mimeForName(file.name),
            if (folder) -1L else file.length(), file.lastModified(), flags)
    }

    fun catalogMedia(root: Entry, path: File, mime: String, size: Long, modified: Long): Entry? {
        val base = root.uri.pathSegments.single()
        val parent = path.parentFile ?: return null
        if (mime == Column.MIME_TYPE_DIR || path.path == base || !allowedSharedPath(base, path.path)) return null
        val writable = if (root.supports(Column.FLAG_DIR_SUPPORTS_CREATE)) Column.FLAG_SUPPORTS_DELETE or Column.FLAG_SUPPORTS_RENAME else 0
        return Entry(root.root, uri(path), uri(parent), path.name, mime, size, modified, writable)
    }

    fun create(parent: Entry, name: String, mime: String): Uri {
        val dst = file(uri(File(file(parent.uri), checkedName(name))))
        val created = if (mime == Column.MIME_TYPE_DIR) dst.mkdir() else dst.createNewFile()
        if (!created) {
            if (dst.exists()) throw NameTaken()
            throw IOException()
        }
        return uri(dst)
    }

    fun rename(entry: Entry, name: String): Entry {
        val from = file(entry.uri)
        val to = file(uri(File(from.parentFile ?: throw OperationUnsupported(), checkedName(name))))
        if (to.exists() && !Files.isSameFile(from.toPath(), to.toPath())) throw NameTaken()
        if (!from.renameTo(to)) throw IOException()
        notifyMedia(from, to)
        return this.entry(entry.root, uri(to), entry.parent) ?: throw IOException()
    }

    fun delete(uri: Uri): Boolean {
        val target = file(uri)
        val wasDirectory = target.isDirectory
        val deleted = target.delete()
        if (deleted && !wasDirectory) notifyMedia(target)
        return deleted
    }

    fun notifyMedia(vararg paths: File) {
        runCatching {
            android.media.MediaScannerConnection.scanFile(context, paths.map { it.path }.toTypedArray(), null, null)
        }
    }
}

internal fun allowedSharedPath(root: String, path: String): Boolean {
    if (path == root) return true
    val prefix = root.trimEnd('/') + "/"
    if (!path.startsWith(prefix)) return false
    val parts = path.removePrefix(prefix).split('/')
    if (parts.any { it.isEmpty() || it == "." || it == ".." }) return false
    return !(parts.first().equals("Android", true) &&
        parts.getOrNull(1)?.lowercase(Locale.ROOT) in protectedAndroidFolders)
}

private val protectedAndroidFolders = setOf("data", "obb")

internal fun mimeForName(name: String): String {
    val extension = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
    return MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: when (Kind.of(name, "")) {
        Kind.Images -> "image/*"
        Kind.Videos -> "video/*"
        Kind.Audio -> "audio/*"
        else -> "application/octet-stream"
    }
}

/** Read-only content URIs, accessible externally only by per-file grants from Android. */
class SharedFileProvider : ContentProvider() {
    private fun file(uri: Uri) = SharedStorage(requireNotNull(context)).file(uri).also {
        if (!it.isFile) throw FileNotFoundException()
    }

    override fun onCreate() = true

    override fun getType(uri: Uri): String = mimeForName(file(uri).name)

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        val file = file(uri)
        val columns = projection?.toList()?.toTypedArray() ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return MatrixCursor(columns, 1).apply {
            addRow(columns.map { column ->
                when (column) {
                    OpenableColumns.DISPLAY_NAME -> file.name
                    OpenableColumns.SIZE -> file.length()
                    else -> null
                }
            })
        }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException()
        return ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()
}
