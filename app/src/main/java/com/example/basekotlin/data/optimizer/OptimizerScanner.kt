package com.example.basekotlin.data.optimizer

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

enum class OptimizerKind { PHOTO, VIDEO }
enum class OptimizerQuality(val percent: Int) { BALANCED(60), BEST(90), SMALL(30) }
enum class OptimizerResolution(val shortSide: Int) { UHD(2160), FHD(1080), HD(720), SD(480) }
enum class OptimizerSaveMode { REPLACE, COPY }

data class OptimizerItem(
    val uri: Uri, val path: String, val name: String, val sizeBytes: Long,
    val width: Int, val height: Int, val added: Long, val durationMs: Long
)

object OptimizerSession {
    var kind = OptimizerKind.PHOTO
    var items: List<OptimizerItem> = emptyList()
}

object OptimizerScanner {
    suspend fun scan(context: Context, kind: OptimizerKind): List<OptimizerItem> = withContext(Dispatchers.IO) {
        val collection = if (kind == OptimizerKind.PHOTO) MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        else MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val columns = mutableListOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DATA,
            MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.WIDTH,
            MediaStore.MediaColumns.HEIGHT, MediaStore.MediaColumns.DATE_ADDED)
        if (kind == OptimizerKind.VIDEO) columns.add(MediaStore.Video.Media.DURATION)
        val results = mutableListOf<OptimizerItem>()
        context.contentResolver.query(collection, columns.toTypedArray(), "${MediaStore.MediaColumns.SIZE} > 0", null,
            "${MediaStore.MediaColumns.DATE_ADDED} DESC")?.use { cursor ->
            val id = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val path = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATA)
            val size = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
            val width = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.WIDTH)
            val height = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.HEIGHT)
            val added = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
            val duration = if (kind == OptimizerKind.VIDEO) cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION) else -1
            while (cursor.moveToNext()) {
                val filePath = cursor.getString(path) ?: continue
                results.add(OptimizerItem(ContentUris.withAppendedId(collection, cursor.getLong(id)),
                    filePath, File(filePath).name, cursor.getLong(size), cursor.getInt(width),
                    cursor.getInt(height), cursor.getLong(added) * 1000,
                    if (duration < 0) 0 else cursor.getLong(duration)))
            }
        }
        results.also { OptimizerSession.kind = kind; OptimizerSession.items = it }
    }
}
