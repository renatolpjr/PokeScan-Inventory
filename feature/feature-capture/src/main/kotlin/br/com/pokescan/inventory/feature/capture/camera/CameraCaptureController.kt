package br.com.pokescan.inventory.feature.capture.camera

import android.content.Context
import android.net.Uri
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.util.UUID
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Captura já em andamento: o pedido foi ignorado (ex.: disparo contínuo + botão). */
class CaptureBusyException : IllegalStateException("Captura já em andamento")

/**
 * Encapsula o CameraX para a tela de captura.
 *
 * - O `ProcessCameraProvider` é obtido uma única vez e o bind só acontece quando
 *   [bind] é chamado explicitamente (não a cada recomposição).
 * - A análise de luminância roda em executor próprio, sem alocação por frame, e
 *   o callback é entregue na main thread.
 * - Apenas uma captura por vez; erros são propagados como [Result.failure].
 */
class CameraCaptureController(context: Context) {

    private val appContext = context.applicationContext
    private val mainExecutor = ContextCompat.getMainExecutor(appContext)
    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val imageCapture = ImageCapture.Builder()
        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
        .build()
    private val capturing = AtomicBoolean(false)
    private var provider: ProcessCameraProvider? = null

    suspend fun bind(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        onLuminance: (Double) -> Unit,
    ) {
        val cameraProvider = provider ?: awaitProvider().also { provider = it }

        val preview = Preview.Builder().build().also {
            it.surfaceProvider = previewView.surfaceProvider
        }
        val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
            .also { useCase ->
                useCase.setAnalyzer(analysisExecutor) { imageProxy ->
                    try {
                        val mean = meanLuminance(imageProxy)
                        mainExecutor.execute { onLuminance(mean) }
                    } finally {
                        imageProxy.close()
                    }
                }
            }

        cameraProvider.unbindAll()
        cameraProvider.bindToLifecycle(
            lifecycleOwner,
            CameraSelector.DEFAULT_BACK_CAMERA,
            preview,
            imageCapture,
            analysis,
        )
    }

    suspend fun capture(batchId: String): Result<String> {
        if (!capturing.compareAndSet(false, true)) return Result.failure(CaptureBusyException())
        return try {
            Result.success(takePicture(batchId))
        } catch (e: ImageCaptureException) {
            Result.failure(e)
        } finally {
            capturing.set(false)
        }
    }

    /** Libera a câmera e o executor de análise. Chamar quando a tela sair de composição. */
    fun release() {
        provider?.unbindAll()
        analysisExecutor.shutdown()
    }

    private suspend fun takePicture(batchId: String): String = suspendCancellableCoroutine { continuation ->
        val outputDir = File(appContext.filesDir, "scans/$batchId").apply { mkdirs() }
        val outputFile = File(outputDir, "${UUID.randomUUID()}.jpg")
        val options = ImageCapture.OutputFileOptions.Builder(outputFile).build()

        imageCapture.takePicture(
            options,
            mainExecutor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    val uri = outputFileResults.savedUri ?: Uri.fromFile(outputFile)
                    if (continuation.isActive) continuation.resume(uri.toString())
                }

                override fun onError(exception: ImageCaptureException) {
                    outputFile.delete()
                    if (continuation.isActive) continuation.resumeWithException(exception)
                }
            },
        )
    }

    private suspend fun awaitProvider(): ProcessCameraProvider = suspendCancellableCoroutine { continuation ->
        val future = ProcessCameraProvider.getInstance(appContext)
        future.addListener(
            {
                runCatching { future.get() }
                    .onSuccess { if (continuation.isActive) continuation.resume(it) }
                    .onFailure { if (continuation.isActive) continuation.resumeWithException(it) }
            },
            mainExecutor,
        )
    }

    private companion object {
        const val SAMPLE_STEP = 4

        /**
         * Média do plano Y amostrando 1 a cada [SAMPLE_STEP] pixels por eixo.
         * Usa leitura absoluta do buffer (sem cópia) e respeita rowStride/pixelStride.
         */
        fun meanLuminance(image: ImageProxy): Double {
            val plane = image.planes.firstOrNull() ?: return 0.0
            val buffer = plane.buffer
            val rowStride = plane.rowStride
            val pixelStride = plane.pixelStride
            val limit = buffer.limit()
            var sum = 0L
            var count = 0
            var y = 0
            while (y < image.height) {
                val rowStart = y * rowStride
                var x = 0
                while (x < image.width) {
                    val index = rowStart + x * pixelStride
                    if (index < limit) {
                        sum += buffer.get(index).toInt() and 0xFF
                        count++
                    }
                    x += SAMPLE_STEP
                }
                y += SAMPLE_STEP
            }
            return if (count == 0) 0.0 else sum.toDouble() / count
        }
    }
}
