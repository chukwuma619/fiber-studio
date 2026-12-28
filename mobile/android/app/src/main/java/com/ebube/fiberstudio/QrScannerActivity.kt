package com.ebube.fiberstudio

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class QrScannerActivity : AppCompatActivity() {
    private lateinit var previewView: PreviewView
    private lateinit var statusText: TextView
    private lateinit var torchButton: Button
    private lateinit var pickPhotoButton: Button

    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val hasDeliveredResult = AtomicBoolean(false)
    private var activeCamera: Camera? = null
    private var torchEnabled = false
    private var lastInvalidStatusAtMs = 0L

    private val decodeHints: Map<DecodeHintType, Any> = mapOf(
        DecodeHintType.TRY_HARDER to true,
        DecodeHintType.CHARACTER_SET to "UTF-8",
    )

    private val pickPhotoLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
            if (uri == null || hasDeliveredResult.get()) {
                return@registerForActivityResult
            }
            decodeImageUri(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_qr_scanner)

        previewView = findViewById(R.id.scannerPreviewView)
        statusText = findViewById(R.id.scannerStatusText)
        torchButton = findViewById(R.id.scannerTorchButton)
        pickPhotoButton = findViewById(R.id.scannerPickPhotoButton)

        findViewById<Button>(R.id.scannerCloseButton).setOnClickListener {
            finish()
        }
        torchButton.setOnClickListener {
            val cam = activeCamera ?: return@setOnClickListener
            torchEnabled = !torchEnabled
            cam.cameraControl.enableTorch(torchEnabled)
            torchButton.text = if (torchEnabled) "Flash On" else "Flash"
        }
        pickPhotoButton.setOnClickListener {
            pickPhotoLauncher.launch("image/*")
        }

        setupInsets()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            statusText.text = "Camera permission needed — tap Choose from Photos or grant Camera permission."
        }
    }

    override fun onDestroy() {
        analysisExecutor.shutdownNow()
        super.onDestroy()
    }

    private fun setupInsets() {
        val root = findViewById<View>(R.id.scannerRoot)
        val topBar = findViewById<View>(R.id.scannerTopBar)
        val bottomBar = findViewById<View>(R.id.scannerBottomBar)
        val topPadBase = topBar.paddingTop
        val bottomPadBase = bottomBar.paddingBottom
        val sidePad = (16 * resources.displayMetrics.density).toInt()
        val bottomSidePad = (20 * resources.displayMetrics.density).toInt()

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val safe = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
            )
            topBar.setPadding(
                sidePad + safe.left,
                topPadBase + safe.top,
                sidePad + safe.right,
                topBar.paddingBottom,
            )
            bottomBar.setPadding(
                bottomSidePad + safe.left,
                bottomBar.paddingTop,
                bottomSidePad + safe.right,
                bottomPadBase + safe.bottom,
            )
            insets
        }
    }

    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)
        cameraProviderFuture.addListener(
            {
                val cameraProvider = runCatching { cameraProviderFuture.get() }.getOrElse {
                    statusText.text = "Camera unavailable — choose a QR image from Photos."
                    return@addListener
                }

                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }

                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also {
                        it.setAnalyzer(analysisExecutor) { imageProxy ->
                            analyzeFrame(imageProxy)
                        }
                    }

                runCatching {
                    cameraProvider.unbindAll()
                    val camera = cameraProvider.bindToLifecycle(
                        this,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis,
                    )
                    activeCamera = camera
                    if (camera.cameraInfo.hasFlashUnit()) {
                        torchButton.visibility = View.VISIBLE
                    }
                }.onFailure {
                    statusText.text = "Camera unavailable — choose a QR image from Photos."
                }
            },
            ContextCompat.getMainExecutor(this),
        )
    }

    private fun analyzeFrame(imageProxy: ImageProxy) {
        try {
            if (hasDeliveredResult.get()) {
                return
            }
            val plane = imageProxy.planes.firstOrNull() ?: return
            val width = imageProxy.width
            val height = imageProxy.height
            val yBytes = extractPackedYPlane(plane, width, height)
            val source = PlanarYUVLuminanceSource(
                yBytes,
                width,
                height,
                0,
                0,
                width,
                height,
                false,
            )
            val decoded = decodeWithFallback(source) ?: return
            handleDecodedPayload(decoded, fromPhoto = false)
        } finally {
            imageProxy.close()
        }
    }

    private fun extractPackedYPlane(
        plane: ImageProxy.PlaneProxy,
        width: Int,
        height: Int,
    ): ByteArray {
        val buffer = plane.buffer
        buffer.rewind()
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride
        if (rowStride == width && pixelStride == 1 && buffer.remaining() >= width * height) {
            return ByteArray(width * height).also { buffer.get(it) }
        }
        val packed = ByteArray(width * height)
        val rowBytes = ByteArray(rowStride)
        for (row in 0 until height) {
            val rowStart = row * rowStride
            if (rowStart >= buffer.limit()) break
            buffer.position(rowStart)
            val copyLen = minOf(rowStride, buffer.remaining())
            buffer.get(rowBytes, 0, copyLen)
            val outOffset = row * width
            if (pixelStride == 1) {
                System.arraycopy(rowBytes, 0, packed, outOffset, minOf(width, copyLen))
            } else {
                for (col in 0 until width) {
                    val srcIdx = col * pixelStride
                    if (srcIdx < copyLen) {
                        packed[outOffset + col] = rowBytes[srcIdx]
                    }
                }
            }
        }
        return packed
    }

    private fun decodeImageUri(uri: Uri) {
        statusText.text = "Scanning selected image…"
        analysisExecutor.execute {
            val bitmap = decodeBoundedBitmap(uri, MAX_PHOTO_DIMENSION_PX)
            if (bitmap == null) {
                runOnUiThread { statusText.text = "Could not open selected image." }
                return@execute
            }
            val decoded = try {
                val width = bitmap.width
                val height = bitmap.height
                val pixels = IntArray(width * height)
                bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
                decodeWithFallback(RGBLuminanceSource(width, height, pixels))
            } finally {
                bitmap.recycle()
            }
            if (decoded == null) {
                runOnUiThread { statusText.text = "No QR code found in selected image." }
            } else {
                handleDecodedPayload(decoded, fromPhoto = true)
            }
        }
    }

    private fun decodeBoundedBitmap(uri: Uri, maxDimPx: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return@runCatching null
        }
        var sampleSize = 1
        while (maxOf(bounds.outWidth / sampleSize, bounds.outHeight / sampleSize) > maxDimPx) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, opts)
        }
    }.getOrNull()

    private fun decodeWithFallback(source: LuminanceSource): String? {
        val reader = QRCodeReader()
        val normal = runCatching {
            reader.decode(BinaryBitmap(HybridBinarizer(source)), decodeHints).text
        }.getOrNull()
        if (!normal.isNullOrEmpty()) {
            return normal
        }
        reader.reset()
        return runCatching {
            reader.decode(BinaryBitmap(HybridBinarizer(source.invert())), decodeHints).text
        }.getOrNull()
    }

    private fun handleDecodedPayload(raw: String, fromPhoto: Boolean) {
        when (val parsed = InvoiceScanParser.parse(raw)) {
            is InvoiceScanParser.ParseResult.ValidTestnetInvoice -> {
                if (hasDeliveredResult.compareAndSet(false, true)) {
                    runOnUiThread {
                        setResult(
                            RESULT_OK,
                            Intent().putExtra(EXTRA_SCANNED_INVOICE, parsed.invoice),
                        )
                        finish()
                    }
                }
            }
            is InvoiceScanParser.ParseResult.MainnetRejected -> {
                updateStatusThrottled(
                    "Mainnet invoice (fibb…) rejected — scan a testnet (fibt1…) invoice.",
                    force = fromPhoto,
                )
            }
            is InvoiceScanParser.ParseResult.Invalid -> {
                updateStatusThrottled(
                    if (fromPhoto) {
                        "Selected image is not a Fiber testnet (fibt1…) invoice."
                    } else {
                        "Not a Fiber invoice — point camera at a fibt1… QR code."
                    },
                    force = fromPhoto,
                )
            }
        }
    }

    private fun updateStatusThrottled(message: String, force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastInvalidStatusAtMs < STATUS_THROTTLE_MS) {
            return
        }
        lastInvalidStatusAtMs = now
        runOnUiThread {
            if (!hasDeliveredResult.get()) {
                statusText.text = message
            }
        }
    }

    companion object {
        const val EXTRA_SCANNED_INVOICE = "extra_scanned_invoice"
        private const val MAX_PHOTO_DIMENSION_PX = 1200
        private const val STATUS_THROTTLE_MS = 1000L
    }
}
