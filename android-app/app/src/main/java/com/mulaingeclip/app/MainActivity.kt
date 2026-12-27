package com.mulaingeclip.app

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private var server: LocalClipServer? = null
    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private val initExecutor = Executors.newSingleThreadExecutor()

    private val filePickerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val cb = filePathCallback
        filePathCallback = null
        if (cb == null) return@registerForActivityResult
        if (result.resultCode == RESULT_OK) {
            val uri = result.data?.data
            cb.onReceiveValue(if (uri != null) arrayOf(uri) else emptyArray())
        } else {
            cb.onReceiveValue(emptyArray())
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Request All Files Access once on Android 11+ so app can save directly to /MulaiNgeClip/
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            try {
                val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                    data = Uri.parse("package:$packageName")
                }
                startActivity(intent)
                Toast.makeText(
                    this,
                    "Aktifkan izin agar folder /MulaiNgeClip/ bisa dibuat di Penyimpanan Internal",
                    Toast.LENGTH_LONG
                ).show()
            } catch (_: Exception) {
                // Ignore if settings intent unavailable
            }
        }

        webView = WebView(this)
        webView.setBackgroundColor(0xFF000000.toInt())
        setContentView(webView)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            cacheMode = WebSettings.LOAD_NO_CACHE
        }

        webView.webViewClient = WebViewClient()
        webView.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                this@MainActivity.filePathCallback?.onReceiveValue(null)
                this@MainActivity.filePathCallback = filePathCallback
                val intent = fileChooserParams?.createIntent() ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                }
                return try {
                    filePickerLauncher.launch(intent)
                    true
                } catch (_: Exception) {
                    this@MainActivity.filePathCallback = null
                    false
                }
            }
        }

        // Start embedded localhost server + initialize bundled yt-dlp & FFmpeg
        initExecutor.execute {
            try {
                YoutubeDL.getInstance().init(applicationContext)
                FFmpeg.getInstance().init(applicationContext)
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Init engine: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }

            try {
                val srv = LocalClipServer(applicationContext, 3000)
                srv.start(120_000, false)
                server = srv
                runOnUiThread {
                    webView.loadUrl("http://127.0.0.1:3000/")
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Server error: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }

            // Silently update yt-dlp to latest stable in background so YouTube downloads always work
            try {
                YoutubeDL.getInstance().updateYoutubeDL(
                    applicationContext,
                    YoutubeDL.UpdateChannel._STABLE
                )
            } catch (_: Exception) {
                // Ignore if offline
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (::webView.isInitialized && webView.canGoBack()) {
            webView.goBack()
        } else {
            super.onBackPressed()
        }
    }

    override fun onDestroy() {
        server?.stop()
        initExecutor.shutdownNow()
        super.onDestroy()
    }
}
