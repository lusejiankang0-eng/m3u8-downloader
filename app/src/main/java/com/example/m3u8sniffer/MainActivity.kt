package com.example.m3u8sniffer

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.Level
import com.arthenica.ffmpegkit.ReturnCode
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.ArrayDeque

class MainActivity : AppCompatActivity() {
    private lateinit var urlEdit: EditText
    private lateinit var recyclerView: RecyclerView
    private lateinit var statusText: TextView
    private lateinit var queueText: TextView
    private lateinit var progressBar: ProgressBar
    private val waiting = ArrayDeque<M3U8Item>()
    private val activeUrls = mutableSetOf<String>()
    private val failedItems = mutableListOf<M3U8Item>()
    private var activeDownloads = 0
    private val maxConcurrentDownloads = 2
    private val adapter by lazy { M3U8Adapter { enqueue(it) } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        urlEdit = findViewById(R.id.urlEdit)
        recyclerView = findViewById(R.id.recyclerView)
        statusText = findViewById(R.id.statusText)
        queueText = findViewById(R.id.queueText)
        progressBar = findViewById(R.id.progressBar)
        recyclerView.layoutManager = LinearLayoutManager(this)
        recyclerView.adapter = adapter
        statusText.text = "粘贴网页地址后打开嗅探；也可以直接粘贴 .m3u8 地址加入队列。"
        restoreHistory()
        updateQueueText()

        findViewById<Button>(R.id.btnPaste).setOnClickListener {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.primaryClip?.getItemAt(0)?.text?.toString()?.let { urlEdit.setText(it.trim()) }
        }
        findViewById<Button>(R.id.btnAddM3u8).setOnClickListener {
            val url = urlEdit.text.toString().trim()
            if (!url.startsWith("http://") && !url.startsWith("https://")) {
                Toast.makeText(this, "请输入完整的 M3U8 http(s) 地址", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (!url.contains(".m3u8", ignoreCase = true)) {
                Toast.makeText(this, "该地址看起来不是 M3U8；网页地址请使用网页嗅探", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            enqueue(M3U8Item(url))
            urlEdit.text.clear()
        }
        findViewById<Button>(R.id.btnSniff).setOnClickListener {
            val url = urlEdit.text.toString().trim()
            if (!url.startsWith("http://") && !url.startsWith("https://")) {
                Toast.makeText(this, "请输入完整的 http(s) 网页地址", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            startActivityForResult(Intent(this, SniffActivity::class.java).apply {
                putExtra(SniffActivity.EXTRA_URL, url)
            }, REQ_SNIFF)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_SNIFF || resultCode != Activity.RESULT_OK) return
        @Suppress("UNCHECKED_CAST")
        val list = data?.getSerializableExtra(SniffActivity.EXTRA_RESULT) as? ArrayList<M3U8Item>
        if (list.isNullOrEmpty()) {
            Toast.makeText(this, "没有嗅探到 M3U8 链接", Toast.LENGTH_SHORT).show()
            return
        }
        adapter.submit(list)
        statusText.text = "嗅探到 ${list.size} 条，点击条目右侧按钮加入下载队列。"
    }

    private fun enqueue(item: M3U8Item) {
        if (waiting.any { it.url == item.url } || activeUrls.contains(item.url)) {
            Toast.makeText(this, "该地址已经在下载队列中", Toast.LENGTH_SHORT).show()
            return
        }
        waiting.addLast(item)
        failedItems.removeAll { it.url == item.url }
        updateQueueText()
        statusText.text = "已加入队列：${item.url}"
        pumpQueue()
    }

    private fun pumpQueue() {
        while (activeDownloads < maxConcurrentDownloads && waiting.isNotEmpty()) {
            val item = waiting.removeFirst()
            activeDownloads++
            activeUrls.add(item.url)
            updateQueueText()
            download(item) { success ->
                activeDownloads = (activeDownloads - 1).coerceAtLeast(0)
                activeUrls.remove(item.url)
                if (success) saveHistory(item.url, "完成") else {
                    failedItems.add(item)
                    saveHistory(item.url, "失败")
                }
                updateQueueText()
                pumpQueue()
            }
        }
        updateQueueText()
    }

    private fun updateQueueText() {
        if (!::queueText.isInitialized) return
        queueText.text = "下载中：$activeDownloads / $maxConcurrentDownloads　等待：${waiting.size}　失败：${failedItems.size}"
    }

    private fun download(item: M3U8Item, onFinished: (Boolean) -> Unit) {
        val outDir = File(getExternalFilesDir(Environment.DIRECTORY_MOVIES), "M3U8Sniffer")
        if (!outDir.exists() && !outDir.mkdirs()) {
            statusText.text = "无法创建视频保存目录"
            onFinished(false)
            return
        }
        val outFile = File(outDir, "video_${System.currentTimeMillis()}.mp4")
        statusText.text = "开始下载：${item.url}"
        progressBar.visibility = View.VISIBLE
        progressBar.isIndeterminate = true
        runFfmpeg(buildArgs(item, outFile, true), outFile, item, true, onFinished)
    }

    private fun buildArgs(item: M3U8Item, outFile: File, useAacFilter: Boolean): Array<String> {
        val args = mutableListOf<String>()
        val headers = mutableListOf<String>()
        if (item.referer.isNotBlank()) headers.add("Referer: ${item.referer}")
        if (item.userAgent.isNotBlank()) headers.add("User-Agent: ${item.userAgent}")
        if (headers.isNotEmpty()) {
            args.add("-headers")
            args.add(headers.joinToString("\r\n", postfix = "\r\n"))
        }
        args.addAll(listOf("-i", item.url, "-c", "copy"))
        if (useAacFilter) args.addAll(listOf("-bsf:a", "aac_adtstoasc"))
        args.addAll(listOf("-movflags", "+faststart", "-y", outFile.absolutePath))
        return args.toTypedArray()
    }

    private fun runFfmpeg(
        args: Array<String>, outFile: File, item: M3U8Item,
        allowAacRetry: Boolean, onFinished: (Boolean) -> Unit
    ) {
        FFmpegKit.executeWithArgumentsAsync(
            args,
            { session ->
                when {
                    ReturnCode.isSuccess(session.returnCode) -> runOnUiThread {
                        progressBar.visibility = View.GONE
                        statusText.text = "完成：${outFile.name}（${outFile.length() / 1024} KB）"
                        Toast.makeText(this, "下载完成：${outFile.name}", Toast.LENGTH_LONG).show()
                        sendBroadcast(Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE, Uri.fromFile(outFile)))
                        onFinished(true)
                    }
                    allowAacRetry && session.output?.contains("aac_adtstoasc", true) == true -> {
                        runOnUiThread { statusText.text = "音频封装兼容重试：${item.url}" }
                        runFfmpeg(buildArgs(item, outFile, false), outFile, item, false, onFinished)
                    }
                    else -> runOnUiThread {
                        progressBar.visibility = View.GONE
                        statusText.text = "下载失败，可重新点击该地址重试：${session.returnCode}"
                        Toast.makeText(this, "下载失败，任务已记入失败列表", Toast.LENGTH_LONG).show()
                        onFinished(false)
                    }
                }
            },
            { log -> if (log.level == Level.ERROR) android.util.Log.e("M3U8Sniffer", log.message) },
            { stats -> runOnUiThread {
                progressBar.isIndeterminate = false
                val p = stats.progress
                if (p > 0) progressBar.progress = p.coerceIn(0, 100)
                statusText.text = "下载并封装中 ${p.coerceAtLeast(0)}%　已用时 ${stats.time}ms"
            } }
        )
    }

    private fun saveHistory(url: String, state: String) {
        val prefs = getSharedPreferences("download_history", MODE_PRIVATE)
        val old = JSONArray(prefs.getString("items", "[]"))
        val next = JSONArray()
        next.put(JSONObject().put("url", url).put("state", state).put("time", System.currentTimeMillis()))
        for (i in 0 until minOf(old.length(), 99)) next.put(old.getJSONObject(i))
        prefs.edit().putString("items", next.toString()).apply()
    }

    private fun restoreHistory() {
        val history = JSONArray(getSharedPreferences("download_history", MODE_PRIVATE).getString("items", "[]"))
        if (history.length() > 0) {
            val latest = history.getJSONObject(0)
            statusText.text = "最近记录：${latest.optString("state")} — ${latest.optString("url")}"
        }
    }

    companion object { private const val REQ_SNIFF = 1001 }
}
