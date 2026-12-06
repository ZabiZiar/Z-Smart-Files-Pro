package dev.ziar.zsmart

import android.content.Context
import android.os.Build
import android.provider.MediaStore
import java.io.File
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal data class CatalogEntry(val entry: Entry, val path: String)

internal data class MediaSnapshot(val volume: String, val token: String, val rows: List<CatalogEntry>)

internal class MediaCatalog(private val context: Context, private val storage: SafStorage) {
    suspend fun changes(roots: List<Entry>, tokens: Map<String, String>): List<MediaSnapshot> {
        if (Build.VERSION.SDK_INT < 30 || !storage.hasDeviceAccess()) return emptyList()
        val job = currentCoroutineContext()
        val direct = roots.filter { storage.isDevice(it.uri) }
        if (direct.isEmpty()) return emptyList()
        val granted = roots.filterNot { storage.isDevice(it.uri) }.map(storage::indexIdentity)
        return MediaStore.getExternalVolumeNames(context).mapNotNull { volume ->
            job.ensureActive()
            val before = token(volume) ?: return@mapNotNull null
            if (tokens[volume] == before) return@mapNotNull null
            val columns = arrayOf(MediaStore.MediaColumns.DATA, MediaStore.MediaColumns.MIME_TYPE,
                MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATE_MODIFIED)
            val uri = MediaStore.Files.getContentUri(volume)
            val rows: List<CatalogEntry> = context.contentResolver.query(uri, columns, "${MediaStore.MediaColumns.MIME_TYPE} IS NOT NULL", null, null)
                ?.use { cursor ->
                    buildList<CatalogEntry> {
                        while (cursor.moveToNext()) {
                            job.ensureActive()
                            val path = cursor.getString(0) ?: continue
                            if (granted.any { path.startsWith("$it/") }) continue
                            val root = direct.firstOrNull { path.startsWith(it.uri.pathSegments.single() + "/") } ?: continue
                            val parsed = File(path)
                            val media = storage.catalogMedia(root, parsed, cursor.getString(1) ?: continue,
                                if (cursor.isNull(2)) -1L else cursor.getLong(2), cursor.getLong(3) * 1000)
                            if (media != null) add(CatalogEntry(media, root.name + "/" + path.removePrefix(root.uri.pathSegments.single() + "/")))
                        }
                    }
                } ?: return@mapNotNull null
            // A subsequent notification will synchronize changes made during the query.
            MediaSnapshot(volume, before, rows.distinctBy { it.entry.uri })
        }
    }

    @androidx.annotation.RequiresApi(30)
    private fun token(volume: String): String? {
        val version = MediaStore.getVersion(context, volume) ?: return null
        return "$version:${MediaStore.getGeneration(context, volume)}"
    }
}

internal fun rootsNeedingBootstrap(current: List<String>, initialized: Set<String>): Set<String> =
    current.filterNot(initialized::contains).toSet()
