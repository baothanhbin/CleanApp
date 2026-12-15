package com.example.basekotlin.ui.largefile

import android.os.Environment
import com.example.basekotlin.data.files.StorageFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

object LargeFileResults {
    @Volatile var largeFiles: List<StorageFile> = emptyList()
}

object LargeFileScanner {
    const val LARGE_FILE_MIN_BYTES = 10_000_000L
    private const val MAX_DEPTH = 12

    suspend fun scan(): List<StorageFile> = withContext(Dispatchers.IO) {
        walk()
            .filter { it.sizeBytes >= LARGE_FILE_MIN_BYTES }
            .sortedByDescending { it.sizeBytes }
            .also { LargeFileResults.largeFiles = it }
    }

    private suspend fun walk(): List<StorageFile> {
        val root = Environment.getExternalStorageDirectory()
        val stack = ArrayDeque<Pair<File, Int>>()
        val found = mutableListOf<StorageFile>()
        stack.add(root to 0)
        var visited = 0
        while (stack.isNotEmpty() && visited++ < 250_000) {
            if (visited and 0xFF == 0) currentCoroutineContext().ensureActive()
            val (node, depth) = stack.removeLast()
            if (node.isDirectory) {
                if (depth < MAX_DEPTH && node.name != "Android") {
                    node.listFiles()?.forEach { stack.add(it to depth + 1) }
                }
            } else if (node.isFile) {
                found.add(StorageFile(node.absolutePath, node.length(), node.lastModified()))
            }
        }
        return found
    }
}
