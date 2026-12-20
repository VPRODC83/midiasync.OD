package app.midiasync.od.media

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import app.midiasync.od.core.LocalFile

/** Lê fotos e vídeos do celular pelo MediaStore (o "índice de mídias" oficial do Android). */
class LocalMedia(private val context: Context) {

    fun all(): List<LocalFile> = query(images = true) + query(images = false)

    /** Mídias com mais de [ageDays] dias nas pastas escolhidas. */
    fun older(ageDays: Int, folders: Set<String>, now: Long = System.currentTimeMillis()): List<LocalFile> {
        val cutoff = now - ageDays * 86_400_000L
        return all().filter { f -> f.takenMillis in 1 until cutoff && folders.any { f.relativePath.startsWith(it, ignoreCase = true) } }
    }

    /** Pastas que contêm mídias, com a quantidade de itens em cada uma. */
    fun folders(): List<Pair<String, Int>> =
        all().groupingBy { it.relativePath }.eachCount().toList().sortedByDescending { it.second }

    fun byIds(ids: Set<Long>): Map<Long, LocalFile> = all().filter { it.id in ids }.associateBy { it.id }

    private fun query(images: Boolean): List<LocalFile> {
        val collection = if (images) MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        else MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_TAKEN,
            MediaStore.MediaColumns.DATE_MODIFIED,
        )
        val out = ArrayList<LocalFile>()
        context.contentResolver.query(collection, projection, null, null, null)?.use { c ->
            val iId = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val iName = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val iPath = c.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
            val iSize = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
            val iTaken = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
            val iMod = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
            while (c.moveToNext()) {
                val id = c.getLong(iId)
                val modified = c.getLong(iMod)
                val taken = c.getLong(iTaken).takeIf { it > 0 } ?: (modified * 1000)
                out.add(
                    LocalFile(
                        id = id,
                        uri = ContentUris.withAppendedId(collection, id).toString(),
                        name = c.getString(iName) ?: "",
                        relativePath = c.getString(iPath) ?: "",
                        size = c.getLong(iSize),
                        takenMillis = taken,
                        modifiedSec = modified,
                        isVideo = !images,
                    )
                )
            }
        }
        return out
    }
}
