package com.example.basekotlin.data.junk

import android.content.Context
import android.media.MediaScannerConnection
import android.os.Environment
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

enum class JunkType { TEMP, AD, PACKAGES, EMPTY_FOLDERS, OTHER }

data class JunkGroup(
    val type: JunkType,
    val files: List<File>,
    val bytes: Long = 0L
)

data class JunkResult(
    val groups: Map<JunkType, JunkGroup>,
    val totalBytes: Long = groups.values.sumOf { it.bytes }
) {
    fun group(type: JunkType): JunkGroup = groups[type] ?: JunkGroup(type, emptyList(), 0L)
}

object JunkRepository {
    private const val CACHE_TTL_MS = 180_000L

    @Volatile var lastResult: JunkResult? = null
    @Volatile var lastScanAtMs: Long = 0L

    fun isFresh(ttlMs: Long = CACHE_TTL_MS): Boolean {
        val result = lastResult ?: return false
        return result.groups.isNotEmpty() && (SystemClock.elapsedRealtime() - lastScanAtMs) < ttlMs
    }

    fun update(result: JunkResult) {
        lastResult = result
        lastScanAtMs = SystemClock.elapsedRealtime()
    }

    fun clear() {
        lastResult = null
        lastScanAtMs = 0L
    }
}

object JunkScanner {
    private val packageExtensions = setOf("apk", "apks", "xapk")
    private val tempExtensions = setOf("tmp", "temp", "bak")
    private val otherExtensions = setOf("log", "qlog")
    private val adDirs = setOf("ad", "ads", ".ad", ".ads", "adcache", "ad_cache", "adscache", "ads_cache", "splashad", "splash_ad", "splashads", "splash_ads", "adsdk")
    private val protectedTopDirs = setOf("android", "dcim", "download", "downloads", "pictures", "movies", "music", "documents", "alarms", "notifications", "podcasts", "ringtones", "audiobooks", "recordings")

    suspend fun scan(): JunkResult = withContext(Dispatchers.IO) {
        val root = Environment.getExternalStorageDirectory()
        val foundFiles = JunkType.entries.associateWith { mutableListOf<File>() }
        val foundBytes = JunkType.entries.associateWith { 0L }.toMutableMap()
        val stack = ArrayDeque<Pair<File, Int>>()
        stack.add(root to 0)
        var visited = 0
        while (stack.isNotEmpty() && visited < 250_000) {
            if (visited and 0xFF == 0) currentCoroutineContext().ensureActive()
            val (dir, depth) = stack.removeLast()
            visited++
            val children = dir.listFiles() ?: continue
            val relative = dir.relativeToOrNull(root)?.invariantSeparatorsPath.orEmpty()
            val top = relative.substringBefore('/').lowercase(Locale.ROOT)
            val protected = top in protectedTopDirs
            if (depth > 0 && children.isEmpty() && !protected) {
                foundFiles.getValue(JunkType.EMPTY_FOLDERS).add(dir)
                continue
            }
            for (child in children) {
                if (child.isDirectory) {
                    val name = child.name.lowercase(Locale.ROOT)
                    if (name == ".thumbnails" || (name in adDirs && !protected)) {
                        val type = if (name == ".thumbnails") JunkType.TEMP else JunkType.AD
                        val addedBytes = collectFiles(child, foundFiles.getValue(type))
                        foundBytes[type] = foundBytes.getValue(type) + addedBytes
                    } else if (depth < 12 && name != "android") {
                        stack.add(child to depth + 1)
                    }
                } else if (child.isFile) {
                    val ext = child.extension.lowercase(Locale.ROOT)
                    val category = when {
                        ext in tempExtensions -> JunkType.TEMP
                        ext in packageExtensions && !protected -> JunkType.PACKAGES
                        ext in otherExtensions -> JunkType.OTHER
                        else -> null
                    }
                    if (category != null) {
                        foundFiles.getValue(category).add(child)
                        foundBytes[category] = foundBytes.getValue(category) + child.length()
                    }
                }
            }
        }
        val groups = foundFiles.mapValues { (type, files) ->
            JunkGroup(type, files, foundBytes.getValue(type))
        }
        JunkResult(groups).also { JunkRepository.update(it) }
    }

    private suspend fun collectFiles(directory: File, result: MutableList<File>): Long {
        val stack = ArrayDeque<File>()
        stack.add(directory)
        var visited = 0
        var totalBytes = 0L
        while (stack.isNotEmpty() && visited++ < 50_000) {
            if (visited and 0xFF == 0) currentCoroutineContext().ensureActive()
            val node = stack.removeLast()
            if (node.isFile) {
                result.add(node)
                totalBytes += node.length()
            } else {
                node.listFiles()?.forEach(stack::add)
            }
        }
        return totalBytes
    }

    suspend fun clean(context: Context, result: JunkResult, selected: Set<JunkType>): Long = withContext(Dispatchers.IO) {
        val root = Environment.getExternalStorageDirectory().canonicalFile
        var deletedBytes = 0L
        val deleted = mutableListOf<String>()
        var processed = 0
        for (type in selected) {
            for (file in result.group(type).files) {
                if (processed++ and 0x3F == 0) currentCoroutineContext().ensureActive()
                val canonical = runCatching { file.canonicalFile }.getOrNull() ?: continue
                if (!canonical.path.startsWith(root.path + File.separator)) continue
                val size = if (canonical.isFile) canonical.length() else 0L
                if (canonical.delete()) {
                    deletedBytes += size
                    deleted.add(canonical.path)
                }
            }
        }
        if (deleted.isNotEmpty()) {
            MediaScannerConnection.scanFile(context, deleted.toTypedArray(), null, null)
        }
        JunkRepository.clear()
        deletedBytes
    }
}
