package com.qin.hazard.inference

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.qin.hazard.data.Detection
import java.io.File
import java.nio.FloatBuffer
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * ONNX Runtime 推理封装（Ultralytics YOLOv8 导出模型）。
 *
 * 规格约定：输入 NCHW [1,3,H,W] float32（0..1），输出 [1, 4+nc, anchors] float32。
 * 与 LiteRT 后端一样，模型创建 / 推理 / 关闭都在同一后台线程。
 */
class OnnxDetector(
    private val context: Context,
    private val config: ModelConfig,
    private val labels: List<String>
) : DetectorApi {

    private val worker = Executors.newSingleThreadExecutor()
    private var environment: OrtEnvironment? = null
    private var session: OrtSession? = null

    @Volatile
    override var acceleratorName: String = "CPU"
        private set

    override fun load() {
        worker.submit { loadOnWorker() }.get()
    }

    override fun detect(bitmap: Bitmap): Pair<List<Detection>, Long> =
        worker.submit<Pair<List<Detection>, Long>> {
            val input = YoloDecoder.preprocess(bitmap, config)
            val start = System.nanoTime()
            val raw = runOnce(input.data)
            val elapsedMs = (System.nanoTime() - start) / 1_000_000
            YoloDecoder.decode(raw, config, labels, input) to elapsedMs
        }.get()

    private fun loadOnWorker() {
        val modelFile = stageModel()
        val env = OrtEnvironment.getEnvironment()
        environment = env
        val options = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(4)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        }
        session = env.createSession(modelFile.readBytes(), options)
        // warm-up：首次运行包含图优化与内存分配
        runOnce(FloatArray(3 * config.inputHeight * config.inputWidth))
    }

    private fun runOnce(data: FloatArray): FloatArray {
        val env = environment ?: error("ONNX 环境未初始化")
        val current = session ?: error("ONNX 模型未加载")
        val shape = longArrayOf(
            1L, 3L,
            config.inputHeight.toLong(),
            config.inputWidth.toLong()
        )
        OnnxTensor.createTensor(env, FloatBuffer.wrap(data), shape).use { input ->
            current.run(mapOf(INPUT_NAME to input)).use { result ->
                val output = result.get(0) as OnnxTensor
                val buffer = output.floatBuffer
                val floats = FloatArray(buffer.remaining())
                buffer.get(floats)
                return floats
            }
        }
    }

    /** 将模型 asset 复制到私有目录并按版本命名；asset 大小变化时重新复制 */
    private fun stageModel(): File {
        val file = File(context.noBackupFilesDir, "${config.modelVersion}-${config.modelFile}")
        val assetSize = runCatching {
            context.assets.openFd(config.modelFile).use { it.length }
        }.getOrNull()
        val needsCopy = !file.isFile || (assetSize != null && file.length() != assetSize)
        if (needsCopy) {
            context.noBackupFilesDir.listFiles()?.forEach {
                if (it.name.endsWith("-${config.modelFile}")) it.delete()
            }
            val tmp = File("${file.path}.tmp")
            context.assets.open(config.modelFile).use { input ->
                tmp.outputStream().use { output -> input.copyTo(output) }
            }
            check(tmp.renameTo(file)) { "模型文件复制失败" }
        }
        return file
    }

    override fun close() {
        try {
            worker.submit {
                runCatching { session?.close() }
                session = null
                // OrtEnvironment 为进程级单例，不在此关闭
            }.get(5, TimeUnit.SECONDS)
        } catch (e: Exception) {
            Log.w(TAG, "关闭 ONNX 模型失败", e)
        } finally {
            worker.shutdown()
        }
    }

    companion object {
        private const val TAG = "OnnxDetector"

        /** Ultralytics 导出的默认输入名 */
        private const val INPUT_NAME = "images"
    }
}
