package com.ritesh.smartdownloadaccelerator

import android.app.Activity
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.*
import android.widget.*
import java.net.URL

class MainActivity : Activity() {
    private lateinit var browser: WebView
    private lateinit var address: EditText
    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private lateinit var engine: DownloadEngine

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        engine = DownloadEngine(this)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(14,14,14,8) }
        root.addView(TextView(this).apply { text = "Smart Download Accelerator"; textSize = 22f; setPadding(0,8,0,10) })
        address = EditText(this).apply { hint = "Website or direct download URL"; isSingleLine = true }
        root.addView(address)
        val buttons = LinearLayout(this)
        buttons.addView(Button(this).apply { text = "Browse"; setOnClickListener { navigate() } }, LinearLayout.LayoutParams(0,-2,1f))
        buttons.addView(Button(this).apply { text = "Download"; setOnClickListener { startDownload(address.text.toString()) } }, LinearLayout.LayoutParams(0,-2,1f))
        root.addView(buttons)
        status = TextView(this).apply { text = "Ready" }
        root.addView(status)
        progress = ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        root.addView(progress,LinearLayout.LayoutParams(-1,12))
        browser = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) { address.setText(url ?: "") }
            }
            setDownloadListener { url, _, _, _, _ -> address.setText(url); startDownload(url) }
        }
        root.addView(browser,LinearLayout.LayoutParams(-1,0,1f))
        setContentView(root)
        browser.loadUrl("https://www.google.com")
    }
    private fun navigate() {
        var s = address.text.toString().trim()
        if (!s.startsWith("http://") && !s.startsWith("https://")) s = if (s.contains(".") && !s.contains(" ")) "https://$s" else "https://www.google.com/search?q=" + s.replace(" ","+")
        browser.loadUrl(s)
    }
    private fun startDownload(link: String) {
        try {
            val u = URL(link)
            require(u.protocol == "http" || u.protocol == "https") { "Only HTTP/HTTPS links are supported" }
            status.text = "Starting download…"
            engine.download(link, object : DownloadEngine.Listener {
                override fun onProgress(percent: Int, message: String) { runOnUiThread { progress.progress = percent; status.text = message } }
                override fun onComplete(path: String) { runOnUiThread { progress.progress = 100; status.text = "Saved: $path" } }
                override fun onError(message: String) { runOnUiThread { status.text = "Error: $message" } }
            })
        } catch (e: Exception) { status.text = e.message ?: "Invalid URL" }
    }
    @Deprecated("Deprecated in Android")
    override fun onBackPressed() { if (::browser.isInitialized && browser.canGoBack()) browser.goBack() else super.onBackPressed() }
}
