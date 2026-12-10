package com.example.basekotlin.data.files

import android.os.Environment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

data class StorageFile(val path: String, val sizeBytes: Long, val modified: Long) {
    val file: File get() = File(path)
    val name: String get() = file.name
}

object FileScanResults {
    @Volatile var largeFiles: List<StorageFile> = emptyList()
    @Volatile var duplicates: List<List<StorageFile>> = emptyList()
}

object StorageFiles {
    const val LARGE_FILE_MIN_BYTES = 10_000_000L
    private const val MAX_DEPTH = 12

    suspend fun largeFiles(): List<StorageFile> = withContext(Dispatchers.IO) {
        walk().filter { it.sizeBytes >= LARGE_FILE_MIN_BYTES }
            .sortedByDescending { it.sizeBytes }.also { FileScanResults.largeFiles = it }
    }

    suspend fun duplicateGroups(): List<List<StorageFile>> = withContext(Dispatchers.IO) {
        val bySize = walk().filter { it.sizeBytes > 0 }.groupBy { it.sizeBytes }
        val result = mutableListOf<List<StorageFile>>()
        bySize.values.filter { it.size > 1 }.forEach { sameSize ->
            sameSize.groupBy { sha256(it.file) }.filterKeys { it != null }.values
                .filter { it.size > 1 }.forEach(result::add)
        }
        result.sortedByDescending { group -> group.sumOf { it.sizeBytes } }
            .also { FileScanResults.duplicates = it }
    }

    private fun walk(): List<StorageFile> {
        val root = Environment.getExternalStorageDirectory()
        val stack = ArrayDeque<Pair<File, Int>>()
        val found = mutableListOf<StorageFile>()
        stack.add(root to 0)
        var visited = 0
        while (stack.isNotEmpty() && visited++ < 250_000) {
            val (node, depth) = stack.removeLast()
            if (node.isDirectory) {
                if (depth < MAX_DEPTH && node.name != "Android")
                    node.listFiles()?.forEach { stack.add(it to depth + 1) }
            } else if (node.isFile) {
                found.add(StorageFile(node.absolutePath, node.length(), node.lastModified()))
            }
        }
        return found
    }

    private fun sha256(file: File): String? = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { stream ->
            val buffer = ByteArray(8192)
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }.getOrNull()
}
