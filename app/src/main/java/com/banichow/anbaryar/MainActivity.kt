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
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.google.android.gms.tasks.Tasks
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
        fun recognizeText(base64Image: String): String {
            var bitmap: Bitmap? = null
            return try {
                val comma = base64Image.indexOf(',')
                val payload = if (comma >= 0) base64Image.substring(comma + 1) else base64Image
                val bytes = Base64.decode(payload, Base64.DEFAULT)
                bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    ?: return ""
                val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                try {
                    val result = Tasks.await(recognizer.process(InputImage.fromBitmap(bitmap, 0)))
                    result.text ?: ""
                } finally {
                    recognizer.close()
                }
            } catch (e: Exception) {
                ""
            } finally {
                bitmap?.recycle()
            }
        }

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
            if (bitmap.width < 80 || bitmap.height < 40) return ""
            val formats = listOf(
                BarcodeFormat.EAN_13, BarcodeFormat.EAN_8,
                BarcodeFormat.UPC_A, BarcodeFormat.UPC_E,
                BarcodeFormat.CODE_128, BarcodeFormat.CODE_39,
                BarcodeFormat.CODE_93, BarcodeFormat.ITF, BarcodeFormat.CODABAR,
                BarcodeFormat.QR_CODE, BarcodeFormat.DATA_MATRIX,
                BarcodeFormat.PDF_417, BarcodeFormat.AZTEC
            )
            val hints = mapOf<DecodeHintType, Any>(
                DecodeHintType.POSSIBLE_FORMATS to formats,
                DecodeHintType.TRY_HARDER to true,
                DecodeHintType.ALSO_INVERTED to true
            )
            val reader = MultiFormatReader()
            reader.setHints(hints)

            // Try the complete image and likely label regions. Product barcodes are
            // commonly small and positioned near the lower edge of the package.
            val w = bitmap.width
            val h = bitmap.height
            val regions = listOf(
                android.graphics.Rect(0, 0, w, h),
                android.graphics.Rect((w * .08).toInt(), (h * .08).toInt(), (w * .92).toInt(), (h * .92).toInt()),
                android.graphics.Rect(0, (h * .42).toInt(), w, h),
                android.graphics.Rect((w * .08).toInt(), (h * .55).toInt(), (w * .92).toInt(), (h * .98).toInt()),
                android.graphics.Rect((w * .15).toInt(), (h * .25).toInt(), (w * .85).toInt(), (h * .78).toInt())
            ).filter { it.width() >= 80 && it.height() >= 40 }

            for (rect in regions) {
                var crop: Bitmap? = null
                try {
                    crop = Bitmap.createBitmap(bitmap, rect.left, rect.top, rect.width(), rect.height())
                    // Upscale small label crops to improve narrow-bar detection.
                    val factor = if (crop.width < 900) minOf(3f, 900f / crop.width) else 1f
                    val working = if (factor > 1f) Bitmap.createScaledBitmap(
                        crop, (crop.width * factor).toInt(), (crop.height * factor).toInt(), true
                    ) else crop
                    try {
                        val cw = working.width
                        val ch = working.height
                        val pixels = IntArray(cw * ch)
                        working.getPixels(pixels, 0, cw, 0, 0, cw, ch)
                        val source = RGBLuminanceSource(cw, ch, pixels)
                        for (angle in listOf(0, 90, 180, 270)) {
                            val rotated = if (angle == 0) source else source.rotateCounterClockwise()
                            for (binarizer in listOf<com.google.zxing.Binarizer>(
                                HybridBinarizer(rotated),
                                com.google.zxing.common.GlobalHistogramBinarizer(rotated)
                            )) {
                                try {
                                    val result = reader.decode(BinaryBitmap(binarizer))
                                    if (!result.text.isNullOrBlank()) return result.text
                                } catch (_: Exception) {
                                    reader.reset()
                                }
                            }
                        }
                    } finally {
                        if (working !== crop) working.recycle()
                    }
                } catch (_: Exception) {
                    // Continue with the next crop/rotation.
                } finally {
                    if (crop != null && crop !== bitmap) crop.recycle()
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
