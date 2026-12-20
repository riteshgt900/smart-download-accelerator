package com.ritesh.smartdownloadaccelerator

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*
import org.json.JSONArray
import org.json.JSONTokener
import java.io.File

class MainActivity : Activity() {
    private lateinit var store: DownloadStore
    private lateinit var root: LinearLayout
    private lateinit var content: LinearLayout
    private var browser: WebView? = null
    private var browserAddress: EditText? = null
    private var currentPage = "Home"
    private var pendingExportPath: String? = null
    private var lightTheme = false
    private val handler = Handler(Looper.getMainLooper())
    private val refresh = object : Runnable {
        override fun run() {
            if (currentPage == "Downloads" && ::content.isInitialized) renderDownloads()
            handler.postDelayed(this, 1200)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = DownloadStore(this)
        store.recoverInterrupted()
        lightTheme = getSharedPreferences("settings", MODE_PRIVATE).getBoolean("light_theme", false)
        requestNotificationPermission()
        buildShell()
        showPage("Home")
        handler.post(refresh)
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 900)
        }
    }

    private fun buildShell() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 12, 16, 8)
            setBackgroundColor(if (lightTheme) Color.rgb(242, 246, 252) else Color.rgb(9, 15, 29))
        }
        val header = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(2, 8, 2, 14) }
        header.addView(text("SMART DOWNLOAD", 12f, accent(), true))
        header.addView(text("Accelerator", 27f, primaryText(), true))
        header.addView(text("Download faster. Manage everything.", 13f, secondaryText()))
        root.addView(header)
        val nav = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("Home", "Downloads", "Browser", "Tools", "Settings").forEach { page ->
            val b = Button(this).apply {
                text = page
                textSize = 11f
                setTextColor(primaryText())
                backgroundTintList = ColorStateList.valueOf(cardColor())
                setOnClickListener { showPage(page) }
            }
            nav.addView(b, LinearLayout.LayoutParams(0, dp(44), 1f))
        }
        root.addView(nav)
        val divider = TextView(this).apply { text = ""; setBackgroundColor(cardColor()) }
        root.addView(divider, LinearLayout.LayoutParams(-1, dp(1)))
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { isFillViewport = true; addView(content) }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun showPage(page: String) {
        currentPage = page
        content.removeAllViews()
        browser?.let { (it.parent as? ViewGroup)?.removeView(it); it.destroy() }
        browser = null
        when (page) {
            "Home" -> renderHome()
            "Downloads" -> renderDownloads()
            "Browser" -> renderBrowser()
            "Tools" -> renderTools()
            "Settings" -> renderSettings()
        }
    }

    private fun renderHome() {
        content.addView(space(12))
        content.addView(card {
            addView(text("Your downloads, under control", 21f, primaryText(), true))
            addView(space(6))
            addView(text("Smart Download Accelerator uses HTTP byte-range downloads when the server supports them. Actual speed still depends on your Wi-Fi, ISP and the source server.", 13f, secondaryText()))
            addView(space(14))
            val input = editText("Paste a direct HTTP/HTTPS download link")
            addView(input)
            addView(space(8))
            addView(actionButton("＋  Add download", true) { addDownload(input.text.toString()) })
        })
        content.addView(space(12))
        val all = store.all()
        val active = all.count { it.status == "DOWNLOADING" || it.status == "QUEUED" }
        val completed = all.count { it.status == "COMPLETED" }
        content.addView(card {
            addView(text("Download overview", 16f, primaryText(), true))
            addView(space(10))
            val stats = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.HORIZONTAL }
            stats.addView(statBox("TOTAL", all.size.toString()), LinearLayout.LayoutParams(0, dp(68), 1f))
            stats.addView(statBox("ACTIVE", active.toString()), LinearLayout.LayoutParams(0, dp(68), 1f))
            stats.addView(statBox("COMPLETED", completed.toString()), LinearLayout.LayoutParams(0, dp(68), 1f))
            addView(stats)
            addView(space(8))
            addView(actionButton("View downloads", false) { showPage("Downloads") })
        })
        content.addView(space(12))
        content.addView(card {
            addView(text("Quick actions", 16f, primaryText(), true))
            addView(space(8))
            addView(actionButton("Open built-in browser", false) { showPage("Browser") })
            addView(space(6))
            addView(actionButton("Add multiple links", false) { showPage("Tools") })
        })
    }

    private fun statBox(label: String, value: String): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(10, 8, 4, 8)
            setBackgroundColor(cardColor())
            addView(text(label, 10f, secondaryText(), true))
            addView(text(value, 22f, accent(), true))
        }
    }

    private fun renderDownloads() {
        if (!::content.isInitialized) return
        content.removeAllViews()
        content.addView(space(12))
        content.addView(text("Downloads & history", 20f, primaryText(), true))
        content.addView(text("Pause, resume, retry, cancel and export completed files.", 12f, secondaryText()))
        content.addView(space(10))
        val items = store.all()
        if (items.isEmpty()) {
            content.addView(card {
                addView(text("No downloads yet", 17f, primaryText(), true))
                addView(text("Paste a direct link on Home or download a file from the built-in browser.", 13f, secondaryText()))
            })
            return
        }
        items.forEach { item ->
            content.addView(space(8))
            content.addView(card {
                addView(text(item.name, 15f, primaryText(), true))
                addView(text(item.status + "  •  " + formatBytes(item.downloaded) + " / " + if (item.total > 0) formatBytes(item.total) else "size unknown", 12f, accent()))
                addView(space(4))
                addView(text(item.url, 11f, secondaryText()))
                if (item.total > 0) {
                    addView(space(6))
                    val bar = ProgressBar(this@MainActivity, null, android.R.attr.progressBarStyleHorizontal).apply {
                        max = 100
                        progress = item.progress
                        progressTintList = ColorStateList.valueOf(accent())
                    }
                    addView(bar, LinearLayout.LayoutParams(-1, dp(8)))
                    addView(text(item.progress.toString() + "%", 11f, secondaryText()))
                }
                if (!item.error.isNullOrBlank()) addView(text(item.error, 11f, Color.rgb(255, 174, 90)))
                addView(space(6))
                val actions = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.HORIZONTAL }
                when (item.status) {
                    "DOWNLOADING" -> actions.addView(actionButton("Pause", false) { DownloadService.command(this@MainActivity, DownloadService.ACTION_PAUSE, item.id); handler.postDelayed({ renderDownloads() }, 250) }, LinearLayout.LayoutParams(0, dp(44), 1f))
                    "COMPLETED" -> actions.addView(actionButton("Export", true) { exportFile(item) }, LinearLayout.LayoutParams(0, dp(44), 1f))
                    else -> if (item.status != "CANCELLED") actions.addView(actionButton(if (item.status == "QUEUED") "Start" else "Resume / Retry", true) {
                        DownloadService.command(this@MainActivity, DownloadService.ACTION_RESUME, item.id)
                        handler.postDelayed({ renderDownloads() }, 350)
                    }, LinearLayout.LayoutParams(0, dp(44), 1f))
                }
                if (item.status != "COMPLETED" && item.status != "CANCELLED") {
                    actions.addView(actionButton("Cancel", false) {
                        DownloadService.command(this@MainActivity, DownloadService.ACTION_CANCEL, item.id)
                        handler.postDelayed({ renderDownloads() }, 250)
                    }, LinearLayout.LayoutParams(0, dp(44), 1f))
                }
                actions.addView(actionButton("Remove", false) {
                    AlertDialog.Builder(this@MainActivity)
                        .setMessage("Remove this entry from download history?")
                        .setNegativeButton("Keep", null)
                        .setPositiveButton("Remove") { _, _ -> store.delete(item.id); renderDownloads() }
                        .show()
                }, LinearLayout.LayoutParams(0, dp(44), 1f))
                addView(actions)
            })
        }
        content.addView(space(10))
        content.addView(actionButton("Clear completed / failed history", false) {
            AlertDialog.Builder(this).setMessage("Remove completed, failed and cancelled entries from history? Downloaded files will remain on disk.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Clear") { _, _ -> store.clearFinished(); renderDownloads() }.show()
        })
    }

    private fun renderBrowser() {
        content.addView(space(10))
        content.addView(text("Built-in browser", 20f, primaryText(), true))
        content.addView(text("Downloads detected by Android WebView are added to your queue.", 12f, secondaryText()))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        browserAddress = editText("Enter a website or search") 
        row.addView(browserAddress, LinearLayout.LayoutParams(0, dp(52), 1f))
        row.addView(actionButton("Go", true) { navigateBrowser() }, LinearLayout.LayoutParams(dp(72), dp(52)))
        content.addView(row)
        val tools = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        tools.addView(actionButton("Grab page links", false) { grabPageLinks(false) }, LinearLayout.LayoutParams(0, dp(44), 1f))
        tools.addView(actionButton("Find media links", false) { grabPageLinks(true) }, LinearLayout.LayoutParams(0, dp(44), 1f))
        content.addView(tools)
        val web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = true
            settings.javaScriptCanOpenWindowsAutomatically = false
            settings.setSupportMultipleWindows(false)
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView?, request: android.webkit.WebResourceRequest?): android.webkit.WebResourceResponse? {
                    val requestUrl = request?.url ?: return null
                    if (AdBlocker.isEnabled(this@MainActivity) && AdBlocker.shouldBlock(requestUrl)) {
                        AdBlocker.recordBlocked()
                        return android.webkit.WebResourceResponse("text/plain", "UTF-8", 204, "No Content", emptyMap(), java.io.ByteArrayInputStream(ByteArray(0)))
                    }
                    return super.shouldInterceptRequest(view, request)
                }

                @Suppress("DEPRECATION")
                override fun shouldInterceptRequest(view: WebView?, url: String?): android.webkit.WebResourceResponse? {
                    val requestUrl = try { Uri.parse(url ?: return null) } catch (_: Exception) { return null }
                    if (AdBlocker.isEnabled(this@MainActivity) && AdBlocker.shouldBlock(requestUrl)) {
                        AdBlocker.recordBlocked()
                        return android.webkit.WebResourceResponse("text/plain", "UTF-8", 204, "No Content", emptyMap(), java.io.ByteArrayInputStream(ByteArray(0)))
                    }
                    return super.shouldInterceptRequest(view, url)
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                    browserAddress?.setText(url ?: "")
                }
            }
            setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
                val fileName = contentDisposition?.substringAfter("filename=", "")?.trim()?.trim('"')
                addDownload(url, fileName)
            }
        }
        browser = web
        content.addView(web, LinearLayout.LayoutParams(-1, dp(520)))
        web.loadUrl("https://www.google.com")
    }

    private fun navigateBrowser() {
        var value = browserAddress?.text?.toString()?.trim().orEmpty()
        if (value.isBlank()) return
        if (!value.startsWith("http://", true) && !value.startsWith("https://", true)) {
            value = if (value.contains(".") && !value.contains(" ")) "https://" + value
            else "https://www.google.com/search?q=" + Uri.encode(value)
        }
        browser?.loadUrl(value)
    }

    private fun grabPageLinks(mediaOnly: Boolean) {
        val web = browser ?: return
        val script = if (mediaOnly) {
            "(function(){return JSON.stringify(Array.from(document.querySelectorAll('video[src],video source[src],audio[src],audio source[src]')).map(e=>e.src).filter(Boolean));})()"
        } else {
            "(function(){return JSON.stringify(Array.from(document.querySelectorAll('a[href]')).map(a=>a.href).filter(h=>/^https?:/i.test(h)).slice(0,100));})()"
        }
        web.evaluateJavascript(script) { value ->
            try {
                val decoded = JSONTokener(value ?: "null").nextValue() as? String ?: "[]"
                val links = JSONArray(decoded)
                val values = ArrayList<String>()
                for (i in 0 until links.length()) values.add(links.getString(i))
                if (values.isEmpty()) {
                    Toast.makeText(this, "No downloadable links found on this page.", Toast.LENGTH_SHORT).show()
                    return@evaluateJavascript
                }
                AlertDialog.Builder(this)
                    .setTitle(if (mediaOnly) "Detected media links" else "Links on this page")
                    .setItems(values.toTypedArray()) { _, which -> addDownload(values[which]) }
                    .setNeutralButton("Add all") { _, _ -> values.forEach { addDownload(it) } }
                    .setNegativeButton("Close", null)
                    .show()
            } catch (_: Exception) {
                Toast.makeText(this, "Could not read links from this page.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun renderTools() {
        content.addView(space(12))
        content.addView(text("Batch downloader", 20f, primaryText(), true))
        content.addView(text("Paste one direct HTTP/HTTPS URL per line. Each link is added to your persistent download list.", 12f, secondaryText()))
        val links = EditText(this).apply {
            hint = "https://example.com/file1.zip\nhttps://example.com/file2.pdf"
            setHintTextColor(secondaryText())
            setTextColor(primaryText())
            textSize = 13f
            minLines = 7
            gravity = android.view.Gravity.TOP
            setPadding(12, 12, 12, 12)
            backgroundTintList = ColorStateList.valueOf(accent())
        }
        content.addView(links, LinearLayout.LayoutParams(-1, dp(180)))
        content.addView(space(8))
        content.addView(actionButton("Add all valid links", true) {
            val candidates = links.text.toString().lines().map { it.trim() }.filter { it.isNotBlank() }
            var added = 0
            candidates.forEach { if (addDownload(it, showToast = false)) added++ }
            Toast.makeText(this, "$added link(s) added to downloads.", Toast.LENGTH_LONG).show()
            showPage("Downloads")
        })
        content.addView(space(14))
        content.addView(card {
            addView(text("Supported inputs", 15f, primaryText(), true))
            addView(text("Direct HTTP and HTTPS file URLs. The source server must allow the app to access the file. Protected streams, DRM media and sign-in-only sources may not expose a downloadable file URL.", 12f, secondaryText()))
        })
    }

    private fun renderSettings() {
        content.addView(space(12))
        content.addView(text("Settings", 20f, primaryText(), true))
        content.addView(space(8))
        content.addView(card {
            addView(text("Parallel connections", 16f, primaryText(), true))
            val current = getSharedPreferences("settings", MODE_PRIVATE).getInt("segments", 4).coerceIn(2, 8)
            val value = text(current.toString() + " segments per large download", 13f, accent())
            addView(value)
            val seek = SeekBar(this@MainActivity).apply {
                max = 6
                progress = current - 2
                progressTintList = ColorStateList.valueOf(accent())
                thumbTintList = ColorStateList.valueOf(accent())
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                        val selected = progress + 2
                        value.text = selected.toString() + " segments per large download"
                        if (fromUser) getSharedPreferences("settings", MODE_PRIVATE).edit().putInt("segments", selected).apply()
                    }
                    override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                    override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
                })
            }
            addView(seek)
            addView(text("More segments can help on some servers, but do not bypass your Wi-Fi, ISP or server bandwidth limit. Start with 4.", 12f, secondaryText()))
        })
        content.addView(space(8))
        content.addView(card {
            addView(text("Privacy & ad blocking", 16f, primaryText(), true))
            addView(space(4))
            addView(text("Blocks many known advertising, tracking and analytics hosts in the built-in browser. This does not filter other apps or every first-party ad.", 12f, secondaryText()))
            addView(space(8))
            val adSwitch = Switch(this@MainActivity).apply {
                text = "Enable strong browser ad blocker"
                setTextColor(primaryText())
                isChecked = AdBlocker.isEnabled(this@MainActivity)
                setOnCheckedChangeListener { _, checked ->
                    AdBlocker.setEnabled(this@MainActivity, checked)
                    Toast.makeText(this@MainActivity, if (checked) "Browser ad blocker enabled." else "Browser ad blocker disabled.", Toast.LENGTH_SHORT).show()
                }
            }
            addView(adSwitch)
            addView(space(4))
            addView(text("Blocked requests this session: " + AdBlocker.blockedCount(), 12f, accent()))
            addView(text("Filtering happens locally in WebView. Some sites may need their own ads or consent scripts to function; turn this off if a site breaks.", 11f, secondaryText()))
        })
        content.addView(space(8))
        content.addView(card {
            val themeSwitch = Switch(this@MainActivity).apply {
                text = "Use light theme"
                setTextColor(primaryText())
                isChecked = lightTheme
                setOnCheckedChangeListener { _, checked ->
                    lightTheme = checked
                    getSharedPreferences("settings", MODE_PRIVATE).edit().putBoolean("light_theme", checked).apply()
                    buildShell()
                    showPage("Settings")
                }
            }
            addView(themeSwitch)
            addView(space(6))
            addView(text("Downloads are stored in the app's private Downloads folder. Use Export on a completed item to copy it to shared storage.", 12f, secondaryText()))
        })
        content.addView(space(8))
        content.addView(actionButton("Clear download history", false) {
            AlertDialog.Builder(this).setMessage("Remove completed, failed and cancelled items from history? Files will not be deleted.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Clear") { _, _ -> store.clearFinished(); Toast.makeText(this, "History cleared.", Toast.LENGTH_SHORT).show() }.show()
        })
    }

    private fun addDownload(rawUrl: String, suggestedName: String? = null, showToast: Boolean = true): Boolean {
        val value = rawUrl.trim()
        val uri = try { Uri.parse(value) } catch (_: Exception) { null }
        if (uri == null || (uri.scheme != "https" && uri.scheme != "http") || uri.host.isNullOrBlank()) {
            if (showToast) Toast.makeText(this, "Enter a valid HTTP or HTTPS download URL.", Toast.LENGTH_LONG).show()
            return false
        }
        val urlName = uri.lastPathSegment?.takeIf { it.isNotBlank() }
        val title = (suggestedName?.takeIf { it.isNotBlank() } ?: urlName ?: "download_" + System.currentTimeMillis() + ".bin")
            .substringAfterLast('/').replace(Regex("[^A-Za-z0-9._ -]"), "_")
            .take(140)
        val id = store.add(value, title)
        DownloadService.command(this, DownloadService.ACTION_START, id)
        if (showToast) Toast.makeText(this, "Added to downloads: " + title, Toast.LENGTH_SHORT).show()
        return true
    }

    private fun exportFile(item: DownloadItem) {
        val path = item.path ?: return
        val file = File(path)
        if (!file.exists()) {
            Toast.makeText(this, "Downloaded file was not found.", Toast.LENGTH_LONG).show()
            return
        }
        pendingExportPath = path
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_TITLE, file.name)
        }
        startActivityForResult(intent, 901)
    }

    @Deprecated("Deprecated in Android")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 901 && resultCode == RESULT_OK && data?.data != null) {
            val source = pendingExportPath
            try {
                if (source != null) {
                    contentResolver.openOutputStream(data.data!!)?.use { output ->
                        File(source).inputStream().use { input -> input.copyTo(output) }
                    }
                    Toast.makeText(this, "File exported successfully.", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                Toast.makeText(this, "Export failed: " + (e.message ?: "unknown error"), Toast.LENGTH_LONG).show()
            } finally {
                pendingExportPath = null
            }
        }
    }

    private fun editText(hintText: String): EditText = EditText(this).apply {
        hint = hintText
        setHintTextColor(secondaryText())
        setTextColor(primaryText())
        textSize = 14f
        isSingleLine = true
        setPadding(12, 4, 12, 4)
        backgroundTintList = ColorStateList.valueOf(accent())
    }

    private fun actionButton(label: String, primary: Boolean, click: () -> Unit): Button =
        Button(this).apply {
            text = label
            textSize = 12f
            isAllCaps = false
            setTextColor(Color.WHITE)
            backgroundTintList = ColorStateList.valueOf(if (primary) accent() else cardColor())
            setOnClickListener { click() }
        }

    private fun text(value: String, size: Float, color: Int, bold: Boolean = false): TextView =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        }

    private fun card(contentBuilder: LinearLayout.() -> Unit): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(14, 14, 14, 14)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(cardColor())
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), if (lightTheme) Color.rgb(220, 227, 238) else Color.rgb(36, 52, 77))
            }
            contentBuilder()
        }

    private fun space(height: Int) = TextView(this).apply { text = ""; layoutParams = LinearLayout.LayoutParams(1, dp(height)) }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun accent() = Color.rgb(28, 145, 255)
    private fun cardColor() = if (lightTheme) Color.WHITE else Color.rgb(20, 30, 49)
    private fun primaryText() = if (lightTheme) Color.rgb(22, 34, 52) else Color.WHITE
    private fun secondaryText() = if (lightTheme) Color.rgb(92, 107, 128) else Color.rgb(169, 184, 205)

    private fun formatBytes(bytes: Long): String {
        if (bytes < 1024) return bytes.toString() + " B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format("%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format("%.1f MB", mb)
        return String.format("%.2f GB", mb / 1024.0)
    }

    override fun onResume() {
        super.onResume()
        if (currentPage == "Downloads" && ::content.isInitialized) renderDownloads()
    }

    override fun onDestroy() {
        handler.removeCallbacks(refresh)
        browser?.stopLoading()
        browser?.destroy()
        browser = null
        super.onDestroy()
    }

    @Deprecated("Deprecated in Android")
    override fun onBackPressed() {
        val web = browser
        if (currentPage == "Browser" && web != null && web.canGoBack()) web.goBack()
        else if (currentPage != "Home") showPage("Home")
        else super.onBackPressed()
    }
}
