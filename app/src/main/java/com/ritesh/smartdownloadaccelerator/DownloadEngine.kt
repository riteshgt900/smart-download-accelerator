package com.ritesh.smartdownloadaccelerator

import android.content.Context
import android.os.Environment
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

class DownloadEngine(private val context: Context) {
    interface Listener { fun onProgress(percent: Int, message: String); fun onComplete(path: String); fun onError(message: String) }
    private val workers = Executors.newFixedThreadPool(8)

    fun download(link: String, listener: Listener) {
        workers.execute {
            try {
                val url = URL(link)
                val probe = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "HEAD"; connectTimeout = 15000; readTimeout = 15000
                    setRequestProperty("Accept-Encoding", "identity")
                }
                val size = probe.getHeaderFieldLong("Content-Length", -1L)
                val supportsRanges = probe.getHeaderField("Accept-Ranges").equals("bytes", true)
                val disposition = probe.getHeaderField("Content-Disposition") ?: ""
                probe.disconnect()
                val filenameParameter = disposition.split(";")
                    .map { it.trim() }
                    .firstOrNull { it.startsWith("filename=", true) || it.startsWith("filename*=", true) }
                val rawHeaderName = filenameParameter?.substringAfter("=")?.trim()?.trim('"')
                val rawName = rawHeaderName?.substringAfter("''", rawHeaderName)
                    ?: url.path.substringAfterLast('/').ifBlank { "download-${System.currentTimeMillis()}.bin" }
                val name = rawName.substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "download.bin" }
                val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
                dir.mkdirs()
                val part = File(dir, "$name.part")
                if (size > 0 && supportsRanges) parallel(url, part, size, listener) else sequential(url, part, size, listener)
                val target = File(dir, name)
                if (target.exists()) target.delete()
                check(part.renameTo(target)) { "Could not finalize downloaded file" }
                listener.onComplete(target.absolutePath)
            } catch (e: Exception) { listener.onError(e.message ?: "Download failed") }
        }
    }

    private fun parallel(url: URL, file: File, size: Long, listener: Listener) {
        val count = 4
        RandomAccessFile(file, "rw").use { it.setLength(size) }
        val done = AtomicLong(0)
        val failed = AtomicBoolean(false)
        val tasks = (0 until count).map { i ->
            val from = size * i / count
            val to = size * (i + 1) / count - 1
            workers.submit {
                var last: Exception? = null
                repeat(3) {
                    if (failed.get()) return@submit
                    var c: HttpURLConnection? = null
                    try {
                        c = (url.openConnection() as HttpURLConnection).apply {
                            connectTimeout = 20000; readTimeout = 30000
                            setRequestProperty("Range", "bytes=$from-$to")
                            setRequestProperty("Accept-Encoding", "identity")
                        }
                        check(c.responseCode == 206) { "Server did not honor byte ranges" }
                        RandomAccessFile(file, "rw").use { out ->
                            out.seek(from)
                            c.inputStream.use { input ->
                                val b = ByteArray(65536); var n: Int; var segment = 0L
                                while (input.read(b).also { n = it } != -1) {
                                    out.write(b,0,n); segment += n
                                    val total = done.addAndGet(n.toLong())
                                    listener.onProgress((total * 100 / size).toInt(), "Downloading · ${total / 1048576} MB")
                                }
                                check(segment == to - from + 1) { "Incomplete segment" }
                            }
                        }
                        return@submit
                    } catch (e: Exception) { last = e } finally { c?.disconnect() }
                }
                failed.set(true)
                throw IllegalStateException(last?.message ?: "Segment failed")
            }
        }
        try { tasks.forEach { it.get() } } catch (e: Exception) { throw IllegalStateException(e.cause?.message ?: "Parallel download failed") }
        check(!failed.get()) { "A download segment failed" }
    }

    private fun sequential(url: URL, file: File, size: Long, listener: Listener) {
        val c = (url.openConnection() as HttpURLConnection).apply { connectTimeout = 20000; readTimeout = 30000 }
        try {
            check(c.responseCode in 200..299) { "HTTP ${c.responseCode}" }
            file.outputStream().use { out ->
                c.inputStream.use { input ->
                    val b = ByteArray(65536); var n: Int; var total = 0L
                    while (input.read(b).also { n = it } != -1) {
                        out.write(b,0,n); total += n
                        val pct = if (size > 0) (total * 100 / size).toInt() else 0
                        listener.onProgress(pct, "Downloading · ${total / 1048576} MB")
                    }
                }
            }
        } finally { c.disconnect() }
    }
}
