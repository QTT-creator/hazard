package com.qin.hazard

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import com.qin.hazard.databinding.ActivityMainBinding
import com.qin.hazard.inference.Detector
import com.qin.hazard.inference.DetectorApi
import com.qin.hazard.inference.LabelMap
import com.qin.hazard.inference.ModelConfig
import com.qin.hazard.inference.OnnxDetector
import com.qin.hazard.rules.PpeRules
import com.qin.hazard.rules.SceneConfig
import java.util.concurrent.Executors
import kotlin.math.min

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val worker = Executors.newSingleThreadExecutor()

    private var detector: DetectorApi? = null
    private var scene: SceneConfig? = null
    private var imageCapture: ImageCapture? = null

    @Volatile
    private var modelReady = false

    /** 预研测试入口：am start --es image <本地图片路径>，模型就绪后自动识别 */
    private var pendingImagePath: String? = null

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                startCamera()
            } else {
                binding.statusText.text = "未授予相机权限，无法抓拍"
            }
        }

    private val pickImage =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri == null) return@registerForActivityResult
            worker.execute {
                val bitmap = runCatching {
                    contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                }.getOrNull()
                if (bitmap == null) {
                    runOnUiThread { binding.statusText.text = "图片读取失败" }
                } else {
                    analyze(bitmap)
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.captureButton.isEnabled = false
        binding.galleryButton.isEnabled = false
        binding.captureButton.setOnClickListener { capture() }
        binding.galleryButton.setOnClickListener { pickImage.launch("image/*") }
        pendingImagePath = intent?.getStringExtra("image")
        loadModel()

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun loadModel() {
        binding.statusText.text = "正在加载模型…"
        worker.execute {
            try {
                val config = ModelConfig.load(this)
                val labels = LabelMap.load(this, config.labelsFile)
                val sceneConfig = SceneConfig.load(this)
                val det: DetectorApi =
                    if (config.runtime.equals("onnxruntime", ignoreCase = true)) {
                        OnnxDetector(this, config, labels)
                    } else {
                        Detector(this, config, labels)
                    }
                det.load()
                detector = det
                scene = sceneConfig
                val testImage = pendingImagePath
                pendingImagePath = null
                runOnUiThread {
                    modelReady = true
                    binding.captureButton.isEnabled = true
                    binding.galleryButton.isEnabled = true
                    binding.statusText.text =
                        "模型已就绪（${det.acceleratorName}）· 场景：${sceneConfig.name}"
                }
                if (testImage != null) {
                    val bitmap = loadTestBitmap(testImage)
                    if (bitmap != null) {
                        analyze(bitmap)
                    } else {
                        runOnUiThread { binding.statusText.text = "测试图片读取失败：$testImage" }
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    binding.statusText.text = "模型加载失败：${e.message}"
                }
            }
        }
    }

    private fun startCamera() {
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            val provider = providerFuture.get()
            val preview = Preview.Builder().build().also {
                it.surfaceProvider = binding.previewView.surfaceProvider
            }
            imageCapture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                .build()
            provider.unbindAll()
            provider.bindToLifecycle(
                this,
                CameraSelector.DEFAULT_BACK_CAMERA,
                preview,
                imageCapture
            )
        }, ContextCompat.getMainExecutor(this))
    }

    private fun capture() {
        val capture = imageCapture ?: run {
            binding.statusText.text = "相机尚未就绪"
            return
        }
        if (!modelReady) {
            binding.statusText.text = "模型尚未就绪，请稍候"
            return
        }
        binding.statusText.text = "抓拍中…"
        binding.overlayView.clear()
        capture.takePicture(
            ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    val bitmap = try {
                        image.toBitmap().rotate(image.imageInfo.rotationDegrees)
                    } finally {
                        image.close()
                    }
                    analyze(bitmap)
                }

                override fun onError(exception: ImageCaptureException) {
                    binding.statusText.text = "抓拍失败：${exception.message}"
                }
            }
        )
    }

    private fun analyze(bitmap: Bitmap) {
        val qualityIssue = checkQuality(bitmap)
        if (qualityIssue != null) {
            binding.overlayView.showResult(bitmap, emptyList())
            binding.statusText.text = "图像质量不合格：$qualityIssue，请重拍"
            binding.resultText.text = ""
            return
        }
        binding.statusText.text = "识别中…"
        worker.execute {
            try {
                val (detections, inferMs) = detector!!.detect(bitmap)
                val findings = PpeRules.evaluate(detections, scene!!)
                runOnUiThread {
                    binding.overlayView.showResult(bitmap, detections)
                    binding.statusText.text =
                        "推理 ${inferMs}ms · 检测到 ${detections.size} 个目标"
                    binding.resultText.text = if (findings.isEmpty()) {
                        "未发现危险因素"
                    } else {
                        findings.joinToString("\n") {
                            "【${it.state.text}】${it.title} — ${it.evidence}"
                        }
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    binding.statusText.text = "识别失败：${e.message}"
                }
            }
        }
    }

    /** 图像质量门控：分辨率与亮度，不合格提示重拍 */
    private fun checkQuality(bitmap: Bitmap): String? {
        if (min(bitmap.width, bitmap.height) < 400) {
            return "分辨率过低（${bitmap.width}x${bitmap.height}）"
        }
        val stepX = (bitmap.width / 64).coerceAtLeast(1)
        val stepY = (bitmap.height / 64).coerceAtLeast(1)
        var sum = 0L
        var count = 0
        var y = 0
        while (y < bitmap.height) {
            var x = 0
            while (x < bitmap.width) {
                val p = bitmap.getPixel(x, y)
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                sum += (r * 299 + g * 587 + b * 114) / 1000
                count++
                x += stepX
            }
            y += stepY
        }
        val brightness = if (count == 0) 0 else (sum / count).toInt()
        return when {
            brightness < 40 -> "过暗（亮度 $brightness）"
            brightness > 220 -> "过亮（亮度 $brightness）"
            else -> null
        }
    }

    /** 支持 "asset:test/xxx.jpg" 与本地文件路径两种来源 */
    private fun loadTestBitmap(source: String): Bitmap? = runCatching {
        if (source.startsWith("asset:")) {
            assets.open(source.removePrefix("asset:")).use { BitmapFactory.decodeStream(it) }
        } else {
            BitmapFactory.decodeFile(source)
        }
    }.getOrNull()

    private fun Bitmap.rotate(degrees: Int): Bitmap =
        if (degrees == 0) {
            this
        } else {
            Bitmap.createBitmap(
                this, 0, 0, width, height,
                Matrix().apply { postRotate(degrees.toFloat()) },
                true
            )
        }

    override fun onDestroy() {
        detector?.close()
        worker.shutdown()
        super.onDestroy()
    }
}
