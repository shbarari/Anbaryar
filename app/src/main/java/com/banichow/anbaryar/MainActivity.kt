package com.banichow.anbaryar

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.webkit.*
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.webkit.WebViewAssetLoader
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import java.io.File

class MainActivity : Activity() {
    private lateinit var webView: WebView
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var cameraUri: Uri? = null
    private var pendingPermission: PermissionRequest? = null
    private lateinit var assetLoader: WebViewAssetLoader
    private val fileRequestCode = 4101
    private val permissionRequestCode = 4102

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        webView = WebView(this)
        assetLoader = WebViewAssetLoader.Builder().addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this)).build()
        setContentView(webView)
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            allowFileAccess = true
            allowContentAccess = true
            // Local bundled HTML may use camera APIs in WebView; app still enforces Android permission.
            allowFileAccessFromFileURLs = true
            allowUniversalAccessFromFileURLs = true
        }
        // The bundled HTML calls this bridge to decode camera frames with ZXing.
        // Decoding is local; no image or barcode data is sent over the network.
        webView.addJavascriptInterface(OfflineBarcodeBridge(), "AnbarNative")
        webView.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) {
                runOnUiThread {
                    val requestedVideo = request.resources.contains(PermissionRequest.RESOURCE_VIDEO_CAPTURE)
                    val requestedAudio = request.resources.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE)
                    val needed = mutableListOf<String>()
                    if (requestedVideo && ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) needed += Manifest.permission.CAMERA
                    if (requestedAudio && ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) needed += Manifest.permission.RECORD_AUDIO
                    if (needed.isEmpty()) {
                        val grant = request.resources.filter { it == PermissionRequest.RESOURCE_VIDEO_CAPTURE || it == PermissionRequest.RESOURCE_AUDIO_CAPTURE }.toTypedArray()
                        if (grant.isNotEmpty()) request.grant(grant) else request.deny()
                    } else {
                        pendingPermission = request
                        requestPermissions(needed.toTypedArray(), permissionRequestCode)
                    }
                }
            }
            override fun onPermissionRequestCanceled(request: PermissionRequest) {
                if (pendingPermission == request) pendingPermission = null
            }
            override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = callback
                launchFileChooser(params)
                return true
            }
        }
        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                return assetLoader.shouldInterceptRequest(request.url)
            }
        }
        webView.loadUrl("https://appassets.androidplatform.net/assets/index.html")
    }

    inner class OfflineBarcodeBridge {
        @JavascriptInterface
        fun decodeBarcode(base64Jpeg: String): String {
            return try {
                val comma = base64Jpeg.indexOf(',')
                val payload = if (comma >= 0) base64Jpeg.substring(comma + 1) else base64Jpeg
                val bytes = Base64.decode(payload, Base64.DEFAULT)
                val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return ""
                try {
                    decodeBitmap(bitmap)
                } finally {
                    bitmap.recycle()
                }
            } catch (_: Exception) {
                ""
            }
        }

        private fun decodeBitmap(bitmap: Bitmap): String {
            val width = bitmap.width
            val height = bitmap.height
            if (width < 80 || height < 40) return ""
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            val source = RGBLuminanceSource(width, height, pixels)
            val hints = mapOf<DecodeHintType, Any>(
                DecodeHintType.POSSIBLE_FORMATS to listOf(
                    BarcodeFormat.EAN_13,
                    BarcodeFormat.EAN_8,
                    BarcodeFormat.UPC_A,
                    BarcodeFormat.UPC_E
                ),
                DecodeHintType.TRY_HARDER to true,
                DecodeHintType.ALSO_INVERTED to true
            )
            val reader = MultiFormatReader()
            reader.setHints(hints)
            val binarizers = listOf<com.google.zxing.Binarizer>(HybridBinarizer(source), com.google.zxing.common.GlobalHistogramBinarizer(source))
            for (angle in listOf(0, 90, 180, 270)) {
                val rotated = if (angle == 0) source else source.rotateCounterClockwise()
                for (binarizer in listOf<com.google.zxing.Binarizer>(HybridBinarizer(rotated), com.google.zxing.common.GlobalHistogramBinarizer(rotated))) {
                    try { return reader.decode(BinaryBitmap(binarizer)).text ?: "" } catch (_: Exception) { reader.reset() }
                }
            }
            return ""
        }
    }

    private fun launchFileChooser(params: WebChromeClient.FileChooserParams) {
        val accepts = params.acceptTypes.flatMap { it.split(",") }.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        val wantsImage = accepts.any { it.startsWith("image/") || it in listOf(".jpg", ".jpeg", ".png", ".webp") }
        val content = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = if (wantsImage) "image/*" else "*/*"
            if (!wantsImage) putExtra(Intent.EXTRA_MIME_TYPES, arrayOf(
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/vnd.ms-excel",
                "text/csv", "application/json", "text/plain", "application/octet-stream"
            ))
        }
        try { startActivityForResult(content, fileRequestCode) } catch (_: Exception) {
            fileCallback?.onReceiveValue(null); fileCallback = null
            Toast.makeText(this, "برنامه‌ای برای انتخاب فایل پیدا نشد", Toast.LENGTH_SHORT).show()
        }
    }

    @Deprecated("Required by WebView file chooser compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != fileRequestCode) return
        val results = when {
            resultCode != RESULT_OK -> null
            data?.clipData != null -> Array(data.clipData!!.itemCount) { data.clipData!!.getItemAt(it).uri }
            data?.data != null -> arrayOf(data.data!!)
            cameraUri != null -> arrayOf(cameraUri!!)
            else -> null
        }
        fileCallback?.onReceiveValue(results)
        fileCallback = null
        cameraUri = null
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != permissionRequestCode) return
        val request = pendingPermission ?: return
        pendingPermission = null
        val cameraGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        val audioGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val allowed = request.resources.filter { resource ->
            when (resource) {
                PermissionRequest.RESOURCE_VIDEO_CAPTURE -> cameraGranted
                PermissionRequest.RESOURCE_AUDIO_CAPTURE -> audioGranted
                else -> false
            }
        }.toTypedArray()
        if (allowed.isNotEmpty()) request.grant(allowed) else request.deny()
    }

    override fun onBackPressed() {
        if (::webView.isInitialized && webView.canGoBack()) webView.goBack() else super.onBackPressed()
    }
}
