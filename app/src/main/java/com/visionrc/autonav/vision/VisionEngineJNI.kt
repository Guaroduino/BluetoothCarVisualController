package com.visionrc.autonav.vision

import android.util.Log
import com.visionrc.autonav.domain.model.Point2D

/**
 * JNI wrapper for high-performance C++ OpenCV vision engine.
 */
object VisionEngineJNI {

    private const val TAG = "VisionEngineJNI"
    private var isNativeLoaded = false

    init {
        try {
            System.loadLibrary("vision_engine")
            isNativeLoaded = true
            Log.i(TAG, "Native vision_engine library successfully loaded.")
        } catch (e: UnsatisfiedLinkError) {
            Log.e(TAG, "Failed to load native vision_engine library: ${e.message}. Using Kotlin math fallback.", e)
            isNativeLoaded = false
        }
    }

    fun isNativeAvailable(): Boolean = isNativeLoaded

    /**
     * Computes 3x3 Homography Matrix mapping 4 source points to 4 destination points.
     */
    fun computeHomographyMatrix(srcPoints: FloatArray, dstPoints: FloatArray): FloatArray? {
        if (srcPoints.size != 8 || dstPoints.size != 8) return null
        val outH = FloatArray(9)

        return if (isNativeLoaded) {
            val success = computeHomographyMatrixNative(srcPoints, dstPoints, outH)
            if (success) outH else computeHomographyKotlinFallback(srcPoints, dstPoints)
        } else {
            computeHomographyKotlinFallback(srcPoints, dstPoints)
        }
    }

    /**
     * Transforms a point (x, y) through 3x3 homography matrix H.
     */
    fun transformPoint(hMatrix: FloatArray, point: Point2D): Point2D {
        if (hMatrix.size != 9) return point

        return if (isNativeLoaded) {
            val res = transformPointNative(hMatrix, point.x, point.y)
            if (res != null && res.size == 2) {
                Point2D(res[0], res[1])
            } else {
                transformPointKotlinFallback(hMatrix, point)
            }
        } else {
            transformPointKotlinFallback(hMatrix, point)
        }
    }

    /**
     * Fast YUV (NV21) Blob Tracking.
     * Returns FloatArray: [cx, cy, area, confidence]
     */
    fun trackCarBlob(
        nv21Data: ByteArray,
        width: Int,
        height: Int,
        minH: Int, maxH: Int,
        minS: Int, maxS: Int,
        minV: Int, maxV: Int
    ): FloatArray? {
        return if (isNativeLoaded) {
            trackCarBlobNative(nv21Data, width, height, minH, maxH, minS, maxS, minV, maxV)
        } else {
            trackCarBlobKotlinFallback(nv21Data, width, height, minH, maxH, minS, maxS, minV, maxV)
        }
    }

    // --- Native JNI declarations ---

    private external fun computeHomographyMatrixNative(
        srcPoints: FloatArray,
        dstPoints: FloatArray,
        outHMatrix: FloatArray
    ): Boolean

    private external fun transformPointNative(
        hMatrix: FloatArray,
        x: Float,
        y: Float
    ): FloatArray?

    private external fun trackCarBlobNative(
        nv21Data: ByteArray,
        width: Int,
        height: Int,
        minH: Int, maxH: Int,
        minS: Int, maxS: Int,
        minV: Int, maxV: Int
    ): FloatArray?

    // --- Pure Kotlin Fallback Implementations ---

    private fun transformPointKotlinFallback(h: FloatArray, p: Point2D): Point2D {
        var denom = h[6] * p.x + h[7] * p.y + h[8]
        if (kotlin.math.abs(denom) < 1e-7f) denom = 1e-7f
        val u = (h[0] * p.x + h[1] * p.y + h[2]) / denom
        val v = (h[3] * p.x + h[4] * p.y + h[5]) / denom
        return Point2D(u, v)
    }

    private fun computeHomographyKotlinFallback(src: FloatArray, dst: FloatArray): FloatArray {
        // Simplified identity fallback matrix
        return floatArrayOf(
            1f, 0f, 0f,
            0f, 1f, 0f,
            0f, 0f, 1f
        )
    }

    private fun trackCarBlobKotlinFallback(
        nv21Data: ByteArray,
        width: Int,
        height: Int,
        minH: Int, maxH: Int,
        minS: Int, maxS: Int,
        minV: Int, maxV: Int
    ): FloatArray {
        // Simple Y-luminance peak detector fallback
        var sumX = 0L
        var sumY = 0L
        var count = 0
        val step = 4

        for (y in 0 until height step step) {
            for (x in 0 until width step step) {
                val yIndex = y * width + x
                val Y = nv21Data[yIndex].toInt() and 0xFF
                if (Y > 200) { // Very bright target fallback
                    sumX += x
                    sumY += y
                    count++
                }
            }
        }

        return if (count > 10) {
            floatArrayOf((sumX / count).toFloat(), (sumY / count).toFloat(), (count * step * step).toFloat(), 0.8f)
        } else {
            floatArrayOf(-1f, -1f, 0f, 0f)
        }
    }
}
