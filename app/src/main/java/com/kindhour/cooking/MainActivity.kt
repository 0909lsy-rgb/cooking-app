package com.kindhour.cooking

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.content.FileProvider
import androidx.webkit.WebViewAssetLoader
import java.io.File
import java.io.FileOutputStream

class MainActivity : ComponentActivity() {

    private lateinit var webView: WebView
    private lateinit var assetLoader: WebViewAssetLoader

    private val baseAssetUrl = "https://appassets.androidplatform.net/assets/index.html"

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        assetLoader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        webView = WebView(this)
        setContentView(webView)

        val settings = webView.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW

        webView.addJavascriptInterface(AndroidShareBridge(), "AndroidShare")

        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView,
                request: WebResourceRequest
            ): WebResourceResponse? {
                return assetLoader.shouldInterceptRequest(request.url)
            }

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                val url = request.url.toString()
                if (url.startsWith("https://appassets.androidplatform.net/")) {
                    return false
                }
                return try {
                    startActivity(Intent(Intent.ACTION_VIEW, request.url))
                    true
                } catch (_: Exception) {
                    true
                }
            }

            override fun onPageFinished(view: WebView, url: String) {
                super.onPageFinished(view, url)
                injectShareShim()
            }
        }

        webView.setDownloadListener { url, _, _, mimeType, _ ->
            if (url.startsWith("data:")) {
                val comma = url.indexOf(',')
                if (comma > 0) {
                    val b64 = url.substring(comma + 1)
                    saveBase64Image(b64, "cook-rank.png", mimeType ?: "image/png")
                }
            }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) {
                    webView.goBack()
                } else {
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle("종료할까요?")
                        .setMessage("《무슨 요리게요》를 닫을까요?")
                        .setPositiveButton("닫기") { _, _ -> finish() }
                        .setNegativeButton("계속하기", null)
                        .show()
                }
            }
        })

        webView.loadUrl(buildTargetUrl(intent))
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val challenge = intent.data?.getQueryParameter("challenge")
        if (!challenge.isNullOrBlank()) {
            webView.loadUrl(buildTargetUrl(intent))
        }
    }

    private fun buildTargetUrl(intent: Intent?): String {
        val challenge = intent?.data?.getQueryParameter("challenge")
        return if (!challenge.isNullOrBlank()) {
            "$baseAssetUrl?challenge=${Uri.encode(challenge)}"
        } else {
            baseAssetUrl
        }
    }

    private fun injectShareShim() {
        val js = """
            (function() {
              if (window.__androidSharePatched) return;
              window.__androidSharePatched = true;
              const origShare = navigator.share ? navigator.share.bind(navigator) : null;
              navigator.share = async function(data) {
                try {
                  if (data && data.files && data.files.length > 0 && window.AndroidShare) {
                    const file = data.files[0];
                    const buf = await file.arrayBuffer();
                    let bin = '';
                    const bytes = new Uint8Array(buf);
                    for (let i = 0; i < bytes.length; i++) bin += String.fromCharCode(bytes[i]);
                    const b64 = btoa(bin);
                    const text = [data.title, data.text, data.url].filter(Boolean).join('\n');
                    window.AndroidShare.shareImage(b64, file.name || 'cook-rank.png', text);
                    return;
                  }
                  if (data && window.AndroidShare) {
                    const text = [data.title, data.text, data.url].filter(Boolean).join('\n');
                    window.AndroidShare.shareText(text);
                    return;
                  }
                } catch (e) {}
                if (origShare) return origShare(data);
              };
            })();
        """.trimIndent()
        webView.evaluateJavascript(js, null)
    }

    private fun saveBase64Image(base64: String, fileName: String, mimeType: String) {
        try {
            val clean = base64.substringAfter("base64,", base64)
            val bytes = Base64.decode(clean, Base64.DEFAULT)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, mimeType)
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/무슨요리게요")
                }
                val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                }
            } else {
                val outFile = File(cacheDir, fileName)
                FileOutputStream(outFile).use { it.write(bytes) }
            }
            runOnUiThread {
                Toast.makeText(this, "이미지를 저장했어요.", Toast.LENGTH_SHORT).show()
            }
        } catch (_: Exception) {
            runOnUiThread {
                Toast.makeText(this, "이미지 저장에 실패했어요.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    inner class AndroidShareBridge {
        @JavascriptInterface
        fun shareText(text: String) {
            runOnUiThread {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, text)
                }
                startActivity(Intent.createChooser(intent, "공유하기"))
            }
        }

        @JavascriptInterface
        fun shareImage(base64: String, fileName: String, text: String) {
            runOnUiThread {
                try {
                    val clean = base64.substringAfter("base64,", base64)
                    val bytes = Base64.decode(clean, Base64.DEFAULT)
                    val outFile = File(cacheDir, fileName.ifBlank { "cook-rank.png" })
                    FileOutputStream(outFile).use { it.write(bytes) }
                    val uri = FileProvider.getUriForFile(
                        this@MainActivity,
                        "${packageName}.fileprovider",
                        outFile
                    )
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "image/png"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        if (text.isNotBlank()) putExtra(Intent.EXTRA_TEXT, text)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    startActivity(Intent.createChooser(intent, "등급 카드 공유"))
                } catch (_: Exception) {
                    if (text.isNotBlank()) shareText(text)
                }
            }
        }

        @JavascriptInterface
        fun saveImage(base64: String, fileName: String, mimeType: String) {
            saveBase64Image(base64, fileName.ifBlank { "cook-rank.png" }, mimeType.ifBlank { "image/png" })
        }
    }
}
