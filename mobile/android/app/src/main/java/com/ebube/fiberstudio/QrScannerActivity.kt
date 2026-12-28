package com.ebube.fiberstudio

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.util.Size
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class QrScannerActivity : AppCompatActivity() {
    private lateinit var previewView: PreviewView
    private lateinit var statusText: TextView
    private lateinit var zoomButton: Button
    private lateinit var torchButton: Button
    private lateinit var pickPhotoButton: Button

    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val hasDeliveredResult = AtomicBoolean(false)
    private lateinit var barcodeScanner: BarcodeScanner
    private var activeCamera: Camera? = null
    private var torchEnabled = false
    private var currentZoomRatio = 1.0f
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

        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()
        barcodeScanner = BarcodeScanning.getClient(options)

        previewView = findViewById(R.id.scannerPreviewView)
        statusText = findViewById(R.id.scannerStatusText)
        zoomButton = findViewById(R.id.scannerZoomButton)
        torchButton = findViewById(R.id.scannerTorchButton)
        pickPhotoButton = findViewById(R.id.scannerPickPhotoButton)

        findViewById<Button>(R.id.scannerCloseButton).setOnClickListener {
            finish()
        }
        zoomButton.setOnClickListener {
            val cam = activeCamera ?: return@setOnClickListener
            val targetZoom = if (currentZoomRatio < 1.5f) 2.0f else 1.0f
            val maxZoom = cam.cameraInfo.zoomState.value?.maxZoomRatio ?: 1.0f
            val minZoom = cam.cameraInfo.zoomState.value?.minZoomRatio ?: 1.0f
            val clamped = targetZoom.coerceIn(minZoom, maxZoom)
            currentZoomRatio = clamped
            cam.cameraControl.setZoomRatio(clamped)
            zoomButton.text = if (clamped >= 1.5f) "2x" else "1x"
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
        setupTouchControls()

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
        barcodeScanner.close()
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

    @SuppressLint("ClickableViewAccessibility")
    private fun setupTouchControls() {
        val scaleDetector = ScaleGestureDetector(
            this,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    val cam = activeCamera ?: return false
                    val zoomState = cam.cameraInfo.zoomState.value ?: return false
                    val nextZoom = (zoomState.zoomRatio * detector.scaleFactor)
                        .coerceIn(zoomState.minZoomRatio, zoomState.maxZoomRatio)
                    currentZoomRatio = nextZoom
                    cam.cameraControl.setZoomRatio(nextZoom)
                    zoomButton.text = if (nextZoom >= 1.5f) "2x" else "1x"
                    return true
                }
            },
        )

        previewView.setOnTouchListener { _, event ->
            scaleDetector.onTouchEvent(event)
            if (event.action == MotionEvent.ACTION_UP && !scaleDetector.isInProgress) {
                focusAt(event.x, event.y)
            }
            true
        }
    }

    private fun focusAt(x: Float, y: Float) {
        val cam = activeCamera ?: return
        val point = previewView.meteringPointFactory.createPoint(x, y)
        val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
            .setAutoCancelDuration(3, TimeUnit.SECONDS)
            .build()
        cam.cameraControl.startFocusAndMetering(action)
    }

    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)
        cameraProviderFuture.addListener(
            {
                val cameraProvider = runCatching { cameraProviderFuture.get() }.getOrElse {
                    statusText.text = "Camera unavailable — choose a QR image from Photos."
                    return@addListener
                }

                val resolutionSelector = ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            Size(1920, 1080),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                        ),
                    )
                    .build()

                val preview = Preview.Builder()
                    .setResolutionSelector(resolutionSelector)
                    .build()
                    .also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }

                val analysis = ImageAnalysis.Builder()
                    .setResolutionSelector(resolutionSelector)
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
                    val maxZoom = camera.cameraInfo.zoomState.value?.maxZoomRatio ?: 1.0f
                    if (maxZoom >= 2.0f) {
                        zoomButton.visibility = View.VISIBLE
                        zoomButton.text = "1x"
                    }
                    previewView.post {
                        if (previewView.width > 0 && previewView.height > 0) {
                            focusAt(previewView.width / 2f, previewView.height / 2f)
                        }
                    }
                }.onFailure {
                    statusText.text = "Camera unavailable — choose a QR image from Photos."
                }
            },
            ContextCompat.getMainExecutor(this),
        )
    }

    @OptIn(ExperimentalGetImage::class)
    private fun analyzeFrame(imageProxy: ImageProxy) {
        if (hasDeliveredResult.get()) {
            imageProxy.close()
            return
        }
        val mediaImage = imageProxy.image
        if (mediaImage == null) {
            imageProxy.close()
            return
        }
        val inputImage = try {
            InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
        } catch (_: Exception) {
            imageProxy.close()
            return
        }

        barcodeScanner.process(inputImage)
            .addOnSuccessListener { barcodes ->
                if (hasDeliveredResult.get()) return@addOnSuccessListener
                for (barcode in barcodes) {
                    val raw = barcode.rawValue?.trim().orEmpty()
                    if (raw.isNotEmpty()) {
                        handleDecodedPayload(raw, fromPhoto = false)
                        break
                    }
                }
            }
            .addOnCompleteListener {
                imageProxy.close()
            }
    }

    private fun decodeImageUri(uri: Uri) {
        statusText.text = "Scanning selected image…"
        val mlKitImage = runCatching { InputImage.fromFilePath(this, uri) }.getOrNull()
        if (mlKitImage != null) {
            barcodeScanner.process(mlKitImage)
                .addOnSuccessListener { barcodes ->
                    val raw = barcodes.firstNotNullOfOrNull { it.rawValue?.trim()?.takeIf(String::isNotEmpty) }
                    if (raw != null) {
                        handleDecodedPayload(raw, fromPhoto = true)
                    } else {
                        decodeImageUriWithZxingFallback(uri)
                    }
                }
                .addOnFailureListener {
                    decodeImageUriWithZxingFallback(uri)
                }
        } else {
            decodeImageUriWithZxingFallback(uri)
        }
    }

    private fun decodeImageUriWithZxingFallback(uri: Uri) {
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
                decodeWithZxingFallback(RGBLuminanceSource(width, height, pixels))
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

    private fun decodeWithZxingFallback(source: LuminanceSource): String? {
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
