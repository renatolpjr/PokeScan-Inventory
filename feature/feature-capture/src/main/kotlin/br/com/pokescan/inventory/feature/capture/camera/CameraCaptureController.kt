package br.com.pokescan.inventory.feature.capture.camera

import android.content.Context
import android.net.Uri
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.io.File
import java.util.UUID
import java.util.concurrent.Executor
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

class CameraCaptureController(
    private val context: Context,
    private val lifecycleOwner: LifecycleOwner,
) {
    private val cameraExecutor: Executor = ContextCompat.getMainExecutor(context)
    private val imageCapture = ImageCapture.Builder().build()

    fun bind(previewView: PreviewView, onLuminance: (Double) -> Unit) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener(
            {
                val provider = providerFuture.get()
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also { analyzer ->
                        analyzer.setAnalyzer(cameraExecutor) { imageProxy ->
                            val buffer = imageProxy.planes.firstOrNull()?.buffer
                            if (buffer != null) {
                                val data = ByteArray(buffer.remaining())
                                buffer.get(data)
                                val mean = data.map { it.toInt() and 0xFF }.average()
                                onLuminance(mean)
                            }
                            imageProxy.close()
                        }
                    }

                provider.unbindAll()
                provider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    imageCapture,
                    analysis,
                )
            },
            cameraExecutor,
        )
    }

    suspend fun capture(batchId: String): String = suspendCancellableCoroutine { continuation ->
        val outputDir = File(context.filesDir, "scans/$batchId").apply { mkdirs() }
        val outputFile = File(outputDir, "${UUID.randomUUID()}.jpg")
        val options = ImageCapture.OutputFileOptions.Builder(outputFile).build()

        imageCapture.takePicture(
            options,
            cameraExecutor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    val uri = outputFileResults.savedUri ?: Uri.fromFile(outputFile)
                    continuation.resume(uri.toString())
                }

                override fun onError(exception: ImageCaptureException) {
                    continuation.resume("")
                }
            },
        )
    }
}
