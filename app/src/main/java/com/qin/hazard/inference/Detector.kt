package com.qin.hazard.inference

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.CompiledModel
import com.google.ai.edge.litert.Environment
import com.google.ai.edge.litert.LiteRtException
import com.google.ai.edge.litert.TensorBuffer
import com.qin.hazard.data.Detection
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * LiteRT 推理封装。
 *
 * 约束（来自 LiteRT 官方实践）：
 * - 模型创建、推理、关闭全部在同一后台线程
 * - TensorBuffer 创建一次、复用、关闭早于模型
 * - 构造后 warm-up 一次（GPU 首次运行含 shader 编译）
 * - GPU 初始化失败自动回退 CPU
 */
class Detector(
    private val context: Context,
    private val config: ModelConfig,
    private val labels: List<String>
) : DetectorApi {

    private val worker = Executors.newSingleThreadExecutor()
    private var model: CompiledModel? = null
    private val inputBuffers = mutableListOf<TensorBuffer>()
    private val outputBuffers = mutableListOf<TensorBuffer>()

    @Volatile
    override var acceleratorName: String = "未知"
        private set

    override fun load() {
        worker.submit { loadOnWorker() }.get()
    }

    /** 返回检测结果与推理耗时（毫秒，含输出回读） */
    override fun detect(bitmap: Bitmap): Pair<List<Detection>, Long> =
        worker.submit<Pair<List<Detection>, Long>> {
            val current = model ?: error("模型未加载")
            val input = YoloDecoder.preprocess(bitmap, config)
            val start = System.nanoTime()
            inputBuffers[0].writeFloat(input.data)
            current.run(inputBuffers, outputBuffers)
            val raw = outputBuffers[0].readFloat()
            val elapsedMs = (System.nanoTime() - start) / 1_000_000
            YoloDecoder.decode(raw, config, labels, input) to elapsedMs
        }.get()

    private fun loadOnWorker() {
        val modelFile = stageModel()
        val created = try {
            CompiledModel.create(
                modelFile.path,
                CompiledModel.Options(Accelerator.GPU),
                environment
            ).also { acceleratorName = "GPU" }
        } catch (e: LiteRtException) {
            Log.w(TAG, "GPU 初始化失败，回退 CPU", e)
            CompiledModel.create(
                modelFile.path,
                CompiledModel.Options(Accelerator.CPU),
                environment
            ).also { acceleratorName = "CPU" }
        }
        model = created
        try {
            inputBuffers += created.createInputBuffers()
            outputBuffers += created.createOutputBuffers()
            val warmUp = FloatArray(config.inputWidth * config.inputHeight * 3)
            inputBuffers[0].writeFloat(warmUp)
            created.run(inputBuffers, outputBuffers)
        } catch (e: Exception) {
            releaseOnWorker()
            throw e
        }
    }

    /** 将模型 asset 复制到私有目录（内存映射，避免 asset 常驻 native 堆）；asset 大小变化时重新复制 */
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
            worker.submit { releaseOnWorker() }.get(5, TimeUnit.SECONDS)
        } catch (e: Exception) {
            Log.w(TAG, "关闭模型失败", e)
        } finally {
            worker.shutdown()
        }
    }

    private fun releaseOnWorker() {
        (inputBuffers + outputBuffers).forEach { runCatching { it.close() } }
        inputBuffers.clear()
        outputBuffers.clear()
        runCatching { model?.close() }
        model = null
    }

    companion object {
        private const val TAG = "Detector"

        /** 进程级复用，GPU 加速器只加载一次 */
        private val environment by lazy { Environment.create() }
    }
}
