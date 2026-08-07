package com.visionrc.autonav.vision

import com.visionrc.autonav.domain.model.CalibrationQuad
import com.visionrc.autonav.domain.model.Point2D

/**
 * Inverse Perspective Mapping (IPM) & Homography Manager.
 * Transforms points between 2D Perspective Camera View and 2D Top-Down Bird's-Eye View.
 */
class PerspectiveTransform(
    val topDownWidth: Float = 1000f,
    val topDownHeight: Float = 1000f
) {
    private var homographyMatrix: FloatArray? = null
    private var inverseHomographyMatrix: FloatArray? = null
    var isCalibrated: Boolean = false
        private set

    /**
     * Calibrate Homography given 4 corner points on camera view space.
     */
    fun calibrate(quad: CalibrationQuad): Boolean {
        val srcPoints = quad.toFloatArray()
        val dstPoints = CalibrationQuad.createStandardTopDownQuad(topDownWidth, topDownHeight)

        val hForward = VisionEngineJNI.computeHomographyMatrix(srcPoints, dstPoints)
        val hInverse = VisionEngineJNI.computeHomographyMatrix(dstPoints, srcPoints)

        return if (hForward != null && hInverse != null) {
            homographyMatrix = hForward
            inverseHomographyMatrix = hInverse
            isCalibrated = true
            true
        } else {
            isCalibrated = false
            false
        }
    }

    /**
     * Map Point from Perspective Camera View to Top-Down 2D View.
     */
    fun toTopDown(cameraPoint: Point2D): Point2D {
        val h = homographyMatrix ?: return cameraPoint
        return VisionEngineJNI.transformPoint(h, cameraPoint)
    }

    /**
     * Map Point from Top-Down 2D View back to Perspective Camera View.
     */
    fun toCameraView(topDownPoint: Point2D): Point2D {
        val hInv = inverseHomographyMatrix ?: return topDownPoint
        return VisionEngineJNI.transformPoint(hInv, topDownPoint)
    }
}
