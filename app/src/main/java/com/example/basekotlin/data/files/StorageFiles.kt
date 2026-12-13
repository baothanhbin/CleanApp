package com.example.basekotlin.data.files

import android.os.Environment
import com.example.basekotlin.util.DevicePerformance
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger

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
    private const val PARTIAL_CHUNK_BYTES = 4096
    private const val FULL_HASH_BUFFER_BYTES = 65_536

    suspend fun largeFiles(): List<StorageFile> = withContext(Dispatchers.IO) {
        walk()
            .filter { it.sizeBytes >= LARGE_FILE_MIN_BYTES }
            .sortedByDescending { it.sizeBytes }
            .also { FileScanResults.largeFiles = it }
    }

    suspend fun duplicateGroups(): List<List<StorageFile>> = withContext(Dispatchers.IO) {
        val sameSizeGroups = walk()
            .filter { it.sizeBytes > 0L }
            .groupBy { it.sizeBytes }
            .values
            .filter { it.size > 1 }

        if (sameSizeGroups.isEmpty()) {
            FileScanResults.duplicates = emptyList()
            return@withContext emptyList()
        }

        val workerCount = minOf(DevicePerformance.fileHashConcurrency(), sameSizeGroups.size)
        val nextIndex = AtomicInteger(0)
        val result = coroutineScope {
            List(workerCount) {
                async(Dispatchers.IO) {
                    val matched = mutableListOf<List<StorageFile>>()
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val idx = nextIndex.getAndIncrement()
                        if (idx >= sameSizeGroups.size) break
                        val sameSize = sameSizeGroups[idx]
                        // Stage 1: fast partial hash (head 4KB + tail 4KB) to eliminate non-duplicates immediately
                        val byPartial = sameSize
                            .groupBy { partialHash(it.file, it.sizeBytes) }
                            .filterKeys { it != null }
                            .values
                            .filter { it.size > 1 }

                        // Stage 2: full SHA-256 only for files matching both size and partial hash
                        for (candidates in byPartial) {
                            currentCoroutineContext().ensureActive()
                            val firstSize = candidates.first().sizeBytes
                            if (firstSize <= PARTIAL_CHUNK_BYTES * 2L) {
                                // Partial hash already covered 100% of file bytes
                                matched.add(candidates)
                            } else {
                                candidates
                                    .groupBy { sha256(it.file) }
                                    .filterKeys { it != null }
                                    .values
                                    .filter { it.size > 1 }
                                    .forEach(matched::add)
                            }
                        }
                    }
                    matched
                }
            }.awaitAll().flatten()
        }

        result.sortedByDescending { group -> group.sumOf { it.sizeBytes } }
            .also { FileScanResults.duplicates = it }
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

    private fun partialHash(file: File, sizeBytes: Long): String? = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(PARTIAL_CHUNK_BYTES)
        RandomAccessFile(file, "r").use { raf ->
            if (sizeBytes <= PARTIAL_CHUNK_BYTES * 2L) {
                while (true) {
                    val count = raf.read(buffer)
                    if (count <= 0) break
                    digest.update(buffer, 0, count)
                }
            } else {
                val headCount = raf.read(buffer)
                if (headCount > 0) digest.update(buffer, 0, headCount)
                raf.seek(sizeBytes - PARTIAL_CHUNK_BYTES)
                val tailCount = raf.read(buffer)
                if (tailCount > 0) digest.update(buffer, 0, tailCount)
            }
        }
        digest.digest().toHexString()
    }.getOrNull()

    private suspend fun sha256(file: File): String? = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered(FULL_HASH_BUFFER_BYTES).use { stream ->
            val buffer = ByteArray(FULL_HASH_BUFFER_BYTES)
            var chunks = 0
            while (true) {
                if (chunks++ and 0x1F == 0) currentCoroutineContext().ensureActive()
                val count = stream.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        digest.digest().toHexString()
    }.getOrNull()

    private fun ByteArray.toHexString(): String {
        val hexChars = CharArray(size * 2)
        val digits = "0123456789abcdef"
        for (i in indices) {
            val v = this[i].toInt() and 0xFF
            hexChars[i * 2] = digits[v ushr 4]
            hexChars[i * 2 + 1] = digits[v and 0x0F]
        }
        return String(hexChars)
    }
}
