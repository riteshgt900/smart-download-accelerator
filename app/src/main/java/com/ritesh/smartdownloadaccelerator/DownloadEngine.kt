package com.ritesh.smartdownloadaccelerator

import android.content.Context
import android.os.Environment
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicLong

object DownloadEngine {
    data class Probe(val length: Long, val rangeSupported: Boolean)

    fun run(
        context: Context,
        item: DownloadItem,
        shouldStop: () -> Boolean,
        onProgress: (Long, Long) -> Unit
    ): File {
        checkStop(shouldStop)
        val url = URL(item.url)
        val probe = probe(url)
        val root = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        if (!root.exists()) root.mkdirs()
        val segmentCount = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
            .getInt("segments", 4).coerceIn(2, 8)
        val finalName = safeName(item.name)
        val result = if (probe.rangeSupported && probe.length > segmentCount * 256L * 1024L) {
            downloadSegments(url, root, item.id, probe.length, segmentCount, shouldStop, onProgress)
        } else {
            downloadSingle(url, root, item.id, probe.length, shouldStop, onProgress)
        }
        val target = uniqueTarget(root, finalName)
        check(result.renameTo(target)) { "Could not move completed file into the download folder." }
        return target
    }

    private fun probe(url: URL): Probe {
        val c = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15000
            readTimeout = 15000
            setRequestProperty("Range", "bytes=0-0")
            setRequestProperty("Accept-Encoding", "identity")
            instanceFollowRedirects = true
        }
        try {
            val code = c.responseCode
            val contentRange = c.getHeaderField("Content-Range") ?: ""
            val rangeLength = Regex("/([0-9]+)$").find(contentRange)?.groupValues?.get(1)?.toLongOrNull()
            val size = rangeLength ?: c.contentLengthLong
            return Probe(size, code == HttpURLConnection.HTTP_PARTIAL && size > 0)
        } finally {
            try { c.inputStream?.close() } catch (_: Exception) { }
            c.disconnect()
        }
    }

    private fun downloadSegments(
        url: URL,
        root: File,
        id: Long,
        total: Long,
        count: Int,
        shouldStop: () -> Boolean,
        onProgress: (Long, Long) -> Unit
    ): File {
        val executor = Executors.newFixedThreadPool(count)
        val progress = AtomicLong(0)
        val parts = (0 until count).map { File(root, "sda_" + id + ".seg" + it) }
        val futures = ArrayList<Future<*>>()
        try {
            for (index in 0 until count) {
                val start = total * index / count
                val end = total * (index + 1) / count - 1
                val part = parts[index]
                val expected = end - start + 1
                if (part.length() > expected) part.delete()
                progress.addAndGet(part.length())
                futures += executor.submit {
                    val existing = part.length()
                    if (existing < expected) {
                        val rangeStart = start + existing
                        val c = (url.openConnection() as HttpURLConnection).apply {
                            connectTimeout = 20000
                            readTimeout = 5000
                            setRequestProperty("Range", "bytes=" + rangeStart + "-" + end)
                            setRequestProperty("Accept-Encoding", "identity")
                        }
                        try {
                            check(c.responseCode == HttpURLConnection.HTTP_PARTIAL) {
                                "Server stopped supporting HTTP byte ranges."
                            }
                            val range = c.getHeaderField("Content-Range") ?: ""
                            check(range.startsWith("bytes " + rangeStart + "-")) { "Server returned an unexpected byte range." }
                            FileOutputStream(part, true).use { output ->
                                c.inputStream.use { input ->
                                    val buffer = ByteArray(64 * 1024)
                                    while (true) {
                                        checkStop(shouldStop)
                                        val read = input.read(buffer)
                                        if (read < 0) break
                                        output.write(buffer, 0, read)
                                        output.flush()
                                        val current = progress.addAndGet(read.toLong())
                                        onProgress(current, total)
                                    }
                                }
                            }
                            check(part.length() == expected) { "A download segment was incomplete. Retry the download." }
                        } finally {
                            c.disconnect()
                        }
                    }
                }
            }
            futures.forEach { it.get() }
            checkStop(shouldStop)
            val merged = File(root, "sda_" + id + ".merge")
            if (merged.exists()) merged.delete()
            FileOutputStream(merged).use { output ->
                parts.forEach { part ->
                    check(part.exists() && part.length() > 0) { "A download segment is missing." }
                    part.inputStream().use { input -> input.copyTo(output) }
                }
            }
            check(merged.length() == total) { "The downloaded file size does not match the server." }
            parts.forEach { it.delete() }
            return merged
        } catch (e: Exception) {
            futures.forEach { it.cancel(true) }
            throw e
        } finally {
            executor.shutdownNow()
        }
    }

    private fun downloadSingle(
        url: URL,
        root: File,
        id: Long,
        total: Long,
        shouldStop: () -> Boolean,
        onProgress: (Long, Long) -> Unit
    ): File {
        val part = File(root, "sda_" + id + ".part")
        var offset = part.length()
        var c = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 20000
            readTimeout = 5000
            setRequestProperty("Accept-Encoding", "identity")
            if (offset > 0) setRequestProperty("Range", "bytes=" + offset + "-")
        }
        try {
            val code = c.responseCode
            val append = offset > 0 && code == HttpURLConnection.HTTP_PARTIAL
            if (offset > 0 && code == HttpURLConnection.HTTP_OK) {
                part.delete()
                offset = 0
            } else {
                check(code == HttpURLConnection.HTTP_OK || code == HttpURLConnection.HTTP_PARTIAL) {
                    "Server returned HTTP " + code
                }
            }
            FileOutputStream(part, append).use { output ->
                c.inputStream.use { input ->
                    val buffer = ByteArray(64 * 1024)
                    var downloaded = offset
                    while (true) {
                        checkStop(shouldStop)
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        onProgress(downloaded, total)
                    }
                }
            }
        } finally {
            c.disconnect()
        }
        if (total > 0) check(part.length() == total) { "Downloaded file size does not match the server. Retry the download." }
        return part
    }

    private fun checkStop(shouldStop: () -> Boolean) {
        if (Thread.currentThread().isInterrupted || shouldStop()) throw InterruptedException("Download paused or cancelled.")
    }

    private fun safeName(value: String): String =
        value.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[^A-Za-z0-9._ -]"), "_")
            .trim()
            .take(140)
            .ifBlank { "download_" + System.currentTimeMillis() + ".bin" }

    private fun uniqueTarget(root: File, name: String): File {
        var candidate = File(root, name)
        if (!candidate.exists()) return candidate
        val base = name.substringBeforeLast('.', name)
        val extension = if (name.contains('.')) "." + name.substringAfterLast('.') else ""
        var index = 1
        while (candidate.exists()) {
            candidate = File(root, base + " (" + index + ")" + extension)
            index++
        }
        return candidate
    }
}
