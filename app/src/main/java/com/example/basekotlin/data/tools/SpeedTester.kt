package com.example.basekotlin.data.tools

import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicLong

data class SpeedResult(val pingMs: Long?, val downloadMbps: Double?, val uploadMbps: Double?)

object SpeedTester {
    private const val DURATION_MS = 6000L
    private const val STREAMS = 3
    private const val DOWN_BYTES = 25_000_000
    private const val UP_BYTES = 2_000_000
    private const val BUFFER_BYTES = 16_384

    private fun open(address: String) = (URL(address).openConnection() as HttpURLConnection).apply {
        connectTimeout = 4000
        readTimeout = 4000
        useCaches = false
    }

    suspend fun test(onStep: suspend (Int) -> Unit): SpeedResult {
        onStep(0)
        val ping = withContext(Dispatchers.IO) {
            (0 until 3).mapNotNull {
                currentCoroutineContext().ensureActive()
                runCatching {
                    val start = SystemClock.elapsedRealtime()
                    open("https://speed.cloudflare.com/__down?bytes=0").run {
                        try {
                            inputStream.use { it.read() }
                            SystemClock.elapsedRealtime() - start
                        } finally {
                            disconnect()
                        }
                    }
                }.getOrNull()
            }.sorted().let { if (it.isEmpty()) null else it[it.size / 2] }
        }
        onStep(1)
        val download = measure { total, end ->
            val connection = open("https://speed.cloudflare.com/__down?bytes=$DOWN_BYTES")
            try {
                connection.inputStream.use { input ->
                    val buffer = ByteArray(BUFFER_BYTES)
                    while (currentCoroutineContext().isActive && SystemClock.elapsedRealtime() < end) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total.addAndGet(count.toLong())
                    }
                }
            } finally {
                connection.disconnect()
            }
        }
        onStep(2)
        val upload = measure { total, end ->
            val connection = open("https://speed.cloudflare.com/__up").apply {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/octet-stream")
                setChunkedStreamingMode(BUFFER_BYTES)
            }
            try {
                val buffer = ByteArray(BUFFER_BYTES)
                connection.outputStream.use { output ->
                    var left = UP_BYTES
                    while (left > 0 && currentCoroutineContext().isActive && SystemClock.elapsedRealtime() < end) {
                        val count = minOf(left, buffer.size)
                        output.write(buffer, 0, count)
                        total.addAndGet(count.toLong())
                        left -= count
                    }
                    output.flush()
                }
                runCatching { connection.inputStream.close() }
            } finally {
                connection.disconnect()
            }
        }
        return SpeedResult(ping, download, upload)
    }

    private suspend fun measure(transfer: suspend (AtomicLong, Long) -> Unit): Double? = withContext(Dispatchers.IO) {
        val total = AtomicLong()
        val start = SystemClock.elapsedRealtime()
        val end = start + DURATION_MS
        coroutineScope {
            (0 until STREAMS).map {
                async {
                    while (isActive && SystemClock.elapsedRealtime() < end) {
                        val before = total.get()
                        val ok = runCatching { transfer(total, end) }.isSuccess
                        if (!ok || total.get() == before) break
                    }
                }
            }.awaitAll()
        }
        val elapsed = (SystemClock.elapsedRealtime() - start).coerceAtLeast(1L)
        total.get().takeIf { it > 0 }?.let { it * 8.0 / (elapsed / 1000.0) / 1_000_000.0 }
    }
}
