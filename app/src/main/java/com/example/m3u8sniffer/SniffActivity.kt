package com.example.m3u8sniffer

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONTokener
import java.util.concurrent.CopyOnWriteArrayList

class SniffActivity : AppCompatActivity() {
    private lateinit var webView: WebView
    private lateinit var progressBar: ProgressBar
    private lateinit var resultText: TextView
    private val found = CopyOnWriteArrayList<M3U8Item>()

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_sniff)
        title = "网页嗅探：在网页中点击播放"
        webView = findViewById(R.id.webView)
        progressBar = findViewById(R.id.progressBar)
        resultText = findViewById(R.id.resultText)
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            userAgentString = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36"
        }
        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                val target = request?.url?.toString()
                if (!target.isNullOrBlank() && looksLikeM3U8(target)) {
                    val h = request.requestHeaders
                    addItem(M3U8Item(target, h["Referer"] ?: h["referer"] ?: "", h["User-Agent"] ?: h["user-agent"] ?: ""))
                }
                return super.shouldInterceptRequest(view, request)
            }
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) { runOnUiThread { progressBar.visibility = android.view.View.VISIBLE } }
            override fun onPageFinished(view: WebView?, url: String?) { runOnUiThread { progressBar.visibility = android.view.View.GONE }; scanPageSource() }
        }
        webView.loadUrl(intent.getStringExtra(EXTRA_URL).orEmpty())
        findViewById<Button>(R.id.btnScan).setOnClickListener { scanPageSource(); Toast.makeText(this, "已重新扫描页面", Toast.LENGTH_SHORT).show() }
        findViewById<Button>(R.id.btnDone).setOnClickListener {
            setResult(Activity.RESULT_OK, Intent().apply { putExtra(EXTRA_RESULT, ArrayList(found)) })
            finish()
        }
        updateResultText()
    }

    private fun looksLikeM3U8(url: String): Boolean {
        val s = url.lowercase()
        return s.contains(".m3u8") || s.contains("m3u8?") || (s.contains("hls") && s.contains("playlist"))
    }
    private fun addItem(item: M3U8Item) {
        if (found.none { it.url == item.url }) { found.add(item); runOnUiThread { updateResultText() } }
    }
    private fun scanPageSource() {
        val js = """(function(){var out=[];var html=document.documentElement.outerHTML;var re=/https?:\\/\\/[^\\s"'<>]+?\\.m3u8[^\\s"'<>]*/gi;var m;while((m=re.exec(html))!==null)out.push(m[0]);var nodes=document.querySelectorAll('video,source,iframe');for(var i=0;i<nodes.length;i++){var s=nodes[i].src||nodes[i].getAttribute('src')||'';if(s&&/\\.m3u8/i.test(s))out.push(s);}return JSON.stringify(Array.from(new Set(out)));})()"""
        webView.evaluateJavascript(js) { result ->
            if (result.isNullOrBlank() || result == "null") return@evaluateJavascript
            try {
                val inner = JSONTokener(result).nextValue()
                if (inner is String) { val arr = JSONArray(inner); for (i in 0 until arr.length()) addItem(M3U8Item(arr.getString(i))) }
            } catch (_: Exception) { }
        }
    }
    private fun updateResultText() {
        resultText.text = if (found.isEmpty()) "暂未发现 M3U8。请在网页中点击播放，等视频加载后重新扫描。" else "已发现 ${found.size} 条：\n" + found.joinToString("\n") { it.url }
    }
    override fun onBackPressed() { if (webView.canGoBack()) webView.goBack() else super.onBackPressed() }
    companion object { const val EXTRA_URL = "extra_url"; const val EXTRA_RESULT = "extra_result" }
}