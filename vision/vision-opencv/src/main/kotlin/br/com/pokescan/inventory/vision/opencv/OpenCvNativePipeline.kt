package br.com.pokescan.inventory.vision.opencv

import android.graphics.Bitmap
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.CvType
import org.opencv.core.Mat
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

            val selected = selectBestQuadrilateral(
                contours = contours,
                imageWidth = bitmap.width,
                imageHeight = bitmap.height,
                minAreaRatio = minAreaRatio,
            ) ?: return null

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
            )
        } finally {
            rgba.release()
            gray.release()
            blurred.release()
            edges.release()
        }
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
