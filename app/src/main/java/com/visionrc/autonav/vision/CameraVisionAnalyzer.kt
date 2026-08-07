package com.visionrc.autonav.vision

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.visionrc.autonav.domain.model.HsvColorRange
import com.visionrc.autonav.domain.model.Point2D
import com.visionrc.autonav.domain.model.TrackingResult
import java.nio.ByteBuffer

/**
 * CameraX Frame Analyzer for real-time car detection and IPM coordinate conversion.
 */
class CameraVisionAnalyzer(
    private val perspectiveTransform: PerspectiveTransform,
    private val onTrackingResult: (TrackingResult) -> Unit
) : ImageAnalysis.Analyzer {

    var activeColorRange: HsvColorRange = HsvColorRange.RED
    var isTrackingEnabled: Boolean = true

    private var yuvBuffer: ByteArray? = null
    private var lastDetectionPoint: Point2D? = null
    private var lastTimestamp: Long = System.currentTimeMillis()

    override fun analyze(image: ImageProxy) {
        if (!isTrackingEnabled) {
            image.close()
            return
        }

        try {
            val width = image.width
            val height = image.height
            val nv21 = yuv420888ToNv21(image)

            val rawResult = VisionEngineJNI.trackCarBlob(
                nv21Data = nv21,
                width = width,
                height = height,
                minH = activeColorRange.minH, maxH = activeColorRange.maxH,
                minS = activeColorRange.minS, maxS = activeColorRange.maxS,
                minV = activeColorRange.minV, maxV = activeColorRange.maxV
            )

            val now = System.currentTimeMillis()
            val dt = (now - lastTimestamp).coerceAtLeast(1) / 1000.0f
            lastTimestamp = now

            if (rawResult != null && rawResult[0] >= 0f && rawResult[1] >= 0f) {
                val camX = rawResult[0]
                val camY = rawResult[1]
                val area = rawResult[2]
                val confidence = rawResult[3]

                val cameraPoint = Point2D(camX, camY)
                val topDownPoint = perspectiveTransform.toTopDown(cameraPoint)

                // Velocity calculation (dx/dt, dy/dt) in top-down space
                val velocity = lastDetectionPoint?.let { prev ->
                    Point2D((topDownPoint.x - prev.x) / dt, (topDownPoint.y - prev.y) / dt)
                } ?: Point2D(0f, 0f)

                lastDetectionPoint = topDownPoint

                val result = TrackingResult(
                    isDetected = true,
                    cameraPoint = cameraPoint,
                    topDownPoint = topDownPoint,
                    velocity = velocity,
                    area = area,
                    confidence = confidence,
                    timestamp = now
                )
                onTrackingResult(result)
            } else {
                onTrackingResult(TrackingResult(isDetected = false, timestamp = now))
            }
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            image.close()
        }
    }

    /**
     * Efficient conversion from YUV_420_888 to NV21 byte array.
     */
    private fun yuv420888ToNv21(image: ImageProxy): ByteArray {
        val width = image.width
        val height = image.height
        val ySize = width * height
        val uvSize = width * height / 2
        val requiredSize = ySize + uvSize

        if (yuvBuffer == null || yuvBuffer!!.size != requiredSize) {
            yuvBuffer = ByteArray(requiredSize)
        }

        val nv21 = yuvBuffer!!

        val yPlane = image.planes[0]
        val uPlane = image.planes[1]
        val vPlane = image.planes[2]

        val yBuffer: ByteBuffer = yPlane.buffer
        val uBuffer: ByteBuffer = uPlane.buffer
        val vBuffer: ByteBuffer = vPlane.buffer

        // Copy Y channel
        val yRowStride = yPlane.rowStride
        var outputOffset = 0
        if (yRowStride == width) {
            yBuffer.get(nv21, 0, ySize)
            outputOffset = ySize
        } else {
            for (i in 0 until height) {
                yBuffer.position(i * yRowStride)
                yBuffer.get(nv21, outputOffset, width)
                outputOffset += width
            }
        }

        // Interleave V and U channels for NV21 format
        val vRowStride = vPlane.rowStride
        val vPixelStride = vPlane.pixelStride
        val uRowStride = uPlane.rowStride
        val uPixelStride = uPlane.pixelStride

        val uvHeight = height / 2
        val uvWidth = width / 2

        for (row in 0 until uvHeight) {
            val vRowStart = row * vRowStride
            val uRowStart = row * uRowStride
            for (col in 0 until uvWidth) {
                val vIndex = vRowStart + col * vPixelStride
                val uIndex = uRowStart + col * uPixelStride
                nv21[outputOffset++] = vBuffer.get(vIndex)
                nv21[outputOffset++] = uBuffer.get(uIndex)
            }
        }

        return nv21
    }
}
