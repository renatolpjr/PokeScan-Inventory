package br.com.pokescan.inventory.vision.opencv

import android.graphics.Bitmap
import br.com.pokescan.inventory.domain.recognition.model.PreprocessPath
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfInt
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

internal data class PerspectiveWarpAttempt(
    val warpedBitmap: Bitmap,
    val contourArea: Double,
    val orderedVertices: List<QuadPoint>,
    /** Quadrilátero da borda ou retângulo mínimo do maior contorno. */
    val strategy: PreprocessPath = PreprocessPath.PERSPECTIVE_WARP,
)

internal interface OpenCvInitializer {
    fun isReady(): Boolean
}

internal class DefaultOpenCvInitializer : OpenCvInitializer {
    override fun isReady(): Boolean = runCatching { OpenCVLoader.initLocal() }.getOrDefault(false)
}

internal interface OpenCvPerspectiveProcessor {
    fun detectAndWarp(
        bitmap: Bitmap,
        targetRatio: Double,
        minAreaRatio: Double,
    ): PerspectiveWarpAttempt?
}

internal class DefaultOpenCvPerspectiveProcessor : OpenCvPerspectiveProcessor {

    override fun detectAndWarp(
        bitmap: Bitmap,
        targetRatio: Double,
        minAreaRatio: Double,
    ): PerspectiveWarpAttempt? {
        val rgba = Mat()
        val gray = Mat()
        val blurred = Mat()
        val edges = Mat()

        return try {
            Utils.bitmapToMat(bitmap, rgba)
            Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
            Imgproc.GaussianBlur(gray, blurred, Size(5.0, 5.0), 0.0)
            Imgproc.Canny(blurred, edges, 50.0, 150.0)

            val contours = mutableListOf<MatOfPoint>()
            val hierarchy = Mat()
            Imgproc.findContours(edges, contours, hierarchy, Imgproc.RETR_LIST, Imgproc.CHAIN_APPROX_SIMPLE)
            hierarchy.release()

            // Ordem medida no emulador (305 imagens, ver docs/avaliacao): o retângulo mínimo do maior
            // contorno externo (carta com a margem da capinha) preserva a linha do rodapé; o
            // quadrilátero robusto, colado à borda impressa, às vezes cortava o rodapé ou, em
            // imagens só da carta, escolhia a janela da ilustração. Por isso ele entra só quando o
            // retângulo externo não existe (antes disso a foto caía no crop central).
            val outer = selectMinAreaRect(edges, bitmap.width, bitmap.height, targetRatio)
            val strategy: PreprocessPath
            val selected = if (outer != null) {
                strategy = PreprocessPath.MIN_AREA_RECT_WARP
                outer
            } else {
                strategy = PreprocessPath.PERSPECTIVE_WARP
                selectRobustQuadrilateral(blurred, bitmap.width, bitmap.height, targetRatio)
                    ?: selectBestQuadrilateral(
                        contours = contours,
                        imageWidth = bitmap.width,
                        imageHeight = bitmap.height,
                        minAreaRatio = minAreaRatio,
                    )
                    ?: return null
            }

            val ordered = CardPerspectiveMath.orderVertices(selected.second) ?: return null
            val destination = CardPerspectiveMath.computeWarpDestination(ordered, targetRatio)

            val sourcePoints = MatOfPoint2f(
                Point(ordered[0].x, ordered[0].y),
                Point(ordered[1].x, ordered[1].y),
                Point(ordered[2].x, ordered[2].y),
                Point(ordered[3].x, ordered[3].y),
            )

            val destinationPoints = MatOfPoint2f(
                Point(0.0, 0.0),
                Point((destination.width - 1).toDouble(), 0.0),
                Point((destination.width - 1).toDouble(), (destination.height - 1).toDouble()),
                Point(0.0, (destination.height - 1).toDouble()),
            )

            val transform = Imgproc.getPerspectiveTransform(sourcePoints, destinationPoints)
            val warped = Mat(destination.height, destination.width, CvType.CV_8UC4, Scalar(0.0, 0.0, 0.0, 255.0))
            Imgproc.warpPerspective(rgba, warped, transform, Size(destination.width.toDouble(), destination.height.toDouble()))

            val outBitmap = Bitmap.createBitmap(destination.width, destination.height, Bitmap.Config.ARGB_8888)
            Utils.matToBitmap(warped, outBitmap)

            sourcePoints.release()
            destinationPoints.release()
            transform.release()
            warped.release()

            PerspectiveWarpAttempt(
                warpedBitmap = outBitmap,
                contourArea = selected.first,
                orderedVertices = ordered,
                strategy = strategy,
            )
        } finally {
            rgba.release()
            gray.release()
            blurred.release()
            edges.release()
        }
    }

    /**
     * Sem quadrilátero perfeito (dedos sobre a borda, capinha, cantos arredondados): usa o
     * retângulo mínimo do maior contorno externo com área de carta (>= 25%) e proporção 63:88 ±15%.
     */
    private fun selectMinAreaRect(
        edges: Mat,
        imageWidth: Int,
        imageHeight: Int,
        targetRatio: Double,
    ): Pair<Double, List<QuadPoint>>? {
        val closed = Mat()
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(7.0, 7.0))
        val hierarchy = Mat()
        val contours = mutableListOf<MatOfPoint>()
        try {
            Imgproc.morphologyEx(edges, closed, Imgproc.MORPH_CLOSE, kernel)
            Imgproc.findContours(closed, contours, hierarchy, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)
            var best: Pair<Double, List<QuadPoint>>? = null
            for (contour in contours) {
                val rect = Imgproc.minAreaRect(MatOfPoint2f(*contour.toArray()))
                val w = rect.size.width
                val h = rect.size.height
                contour.release()
                if (w <= 0.0 || h <= 0.0) continue
                val area = w * h
                val ratio = minOf(w, h) / maxOf(w, h)
                if (area < imageWidth.toDouble() * imageHeight * MIN_RECT_AREA_RATIO) continue
                if (kotlin.math.abs(ratio - targetRatio) > targetRatio * RATIO_TOLERANCE) continue
                if (best == null || area > best.first) {
                    val corners = arrayOfNulls<Point>(4)
                    rect.points(corners)
                    best = area to corners.filterNotNull().map { QuadPoint(it.x, it.y) }
                }
            }
            return best
        } finally {
            closed.release()
            kernel.release()
            hierarchy.release()
        }
    }

    /**
     * Cinza desfocado → duas máscaras (bordas do Canny com limiares pela mediana, dilatadas e
     * fechadas; e limiar de Otsu, a carta contra o fundo) → contornos externos → casco convexo →
     * approxPolyDP com tolerância crescente até sobrarem 4 cantos → o maior com cara de carta
     * ([CardPerspectiveMath.cardQuadScore]). Mesmo algoritmo do protótipo `proto/crop_proto.py`.
     */
    private fun selectRobustQuadrilateral(
        blurredGray: Mat,
        imageWidth: Int,
        imageHeight: Int,
        targetRatio: Double,
    ): Pair<Double, List<QuadPoint>>? {
        val masks = mutableListOf<Mat>()
        try {
            val (low, high) = CardPerspectiveMath.cannyThresholds(median(blurredGray))
            val edges = Mat()
            Imgproc.Canny(blurredGray, edges, low, high)
            val dilateKernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0))
            val closeKernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(9.0, 9.0))
            Imgproc.dilate(edges, edges, dilateKernel)
            Imgproc.morphologyEx(edges, edges, Imgproc.MORPH_CLOSE, closeKernel)
            dilateKernel.release()
            closeKernel.release()
            masks += edges

            val otsu = Mat()
            Imgproc.threshold(blurredGray, otsu, 0.0, 255.0, Imgproc.THRESH_BINARY_INV + Imgproc.THRESH_OTSU)
            val otsuKernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(15.0, 15.0))
            Imgproc.morphologyEx(otsu, otsu, Imgproc.MORPH_CLOSE, otsuKernel)
            otsuKernel.release()
            masks += otsu

            var best: Pair<Double, List<QuadPoint>>? = null
            var bestScore = 0.0
            for (mask in masks) {
                val contours = mutableListOf<MatOfPoint>()
                val hierarchy = Mat()
                Imgproc.findContours(mask, contours, hierarchy, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)
                hierarchy.release()
                for (contour in contours) {
                    val area = Imgproc.contourArea(contour)
                    val corners = if (area > 0.0) fourCorners(contour) else null
                    contour.release()
                    corners ?: continue
                    val score = CardPerspectiveMath.cardQuadScore(corners, area, imageWidth, imageHeight, targetRatio) ?: continue
                    if (score > bestScore) {
                        bestScore = score
                        best = area to corners
                    }
                }
            }
            return best
        } finally {
            masks.forEach { it.release() }
        }
    }

    /** Casco convexo do contorno simplificado até 4 cantos (cantos arredondados viram vértices). */
    private fun fourCorners(contour: MatOfPoint): List<QuadPoint>? {
        val hullIndices = MatOfInt()
        val hull2f = MatOfPoint2f()
        val approx = MatOfPoint2f()
        try {
            Imgproc.convexHull(contour, hullIndices)
            val points = contour.toArray()
            val hullPoints = hullIndices.toArray().map { points[it] }
            if (hullPoints.size < 4) return null
            hull2f.fromList(hullPoints)
            val perimeter = Imgproc.arcLength(hull2f, true)
            for (epsilon in HULL_EPSILONS) {
                Imgproc.approxPolyDP(hull2f, approx, epsilon * perimeter, true)
                val result = approx.toArray()
                if (result.size == 4) return result.map { QuadPoint(it.x, it.y) }
            }
            return null
        } finally {
            hullIndices.release()
            hull2f.release()
            approx.release()
        }
    }

    /** Mediana dos tons de cinza (histograma de 256 posições). */
    private fun median(gray: Mat): Double {
        val bytes = ByteArray((gray.total() * gray.channels()).toInt())
        gray.get(0, 0, bytes)
        val histogram = LongArray(256)
        for (b in bytes) histogram[b.toInt() and 0xFF]++
        return CardPerspectiveMath.histogramMedian(histogram)
    }

    private companion object {
        const val MIN_RECT_AREA_RATIO = 0.25
        const val RATIO_TOLERANCE = 0.15
        val HULL_EPSILONS = doubleArrayOf(0.02, 0.03, 0.04, 0.05, 0.06, 0.08)
    }

    private fun selectBestQuadrilateral(
        contours: List<MatOfPoint>,
        imageWidth: Int,
        imageHeight: Int,
        minAreaRatio: Double,
    ): Pair<Double, List<QuadPoint>>? {
        var bestArea = 0.0
        var bestPoints: List<QuadPoint>? = null

        contours.forEach { contour ->
            val area = Imgproc.contourArea(contour)

            if (!CardPerspectiveMath.isAreaAboveMinimum(area, imageWidth, imageHeight, minAreaRatio)) {
                contour.release()
                return@forEach
            }

            val contour2f = MatOfPoint2f(*contour.toArray())
            val perimeter = Imgproc.arcLength(contour2f, true)
            val approx = MatOfPoint2f()
            Imgproc.approxPolyDP(contour2f, approx, 0.02 * perimeter, true)

            val points = approx.toArray().map { QuadPoint(it.x, it.y) }
            if (points.size == 4) {
                val poly = MatOfPoint(*approx.toArray())
                val convex = Imgproc.isContourConvex(poly)
                if (convex && area > bestArea) {
                    bestArea = area
                    bestPoints = points
                }
                poly.release()
            }

            contour2f.release()
            approx.release()
            contour.release()
        }

        val selectedPoints = bestPoints ?: return null
        return bestArea to selectedPoints
    }
}
