package com.visionrc.autonav.domain.model

/**
 * Represents a 2D Cartesian Coordinate Point.
 */
data class Point2D(
    val x: Float = 0f,
    val y: Float = 0f
) {
    fun distanceTo(other: Point2D): Float {
        val dx = x - other.x
        val dy = y - other.y
        return kotlin.math.sqrt(dx * dx + dy * dy)
    }

    operator fun plus(other: Point2D) = Point2D(x + other.x, y + other.y)
    operator fun minus(other: Point2D) = Point2D(x - other.x, y - other.y)
    operator fun times(factor: Float) = Point2D(x * factor, y * factor)
}

/**
 * 4-Point Polygon Quad for Perspective Homography Calibration.
 */
data class CalibrationQuad(
    var topLeft: Point2D = Point2D(100f, 100f),
    var topRight: Point2D = Point2D(500f, 100f),
    var bottomRight: Point2D = Point2D(500f, 400f),
    var bottomLeft: Point2D = Point2D(100f, 400f)
) {
    fun toFloatArray(): FloatArray {
        return floatArrayOf(
            topLeft.x, topLeft.y,
            topRight.x, topRight.y,
            bottomRight.x, bottomRight.y,
            bottomLeft.x, bottomLeft.y
        )
    }

    companion object {
        fun createDefault(width: Float, height: Float): CalibrationQuad {
            val marginX = width * 0.15f
            val marginY = height * 0.15f
            return CalibrationQuad(
                topLeft = Point2D(marginX, marginY),
                topRight = Point2D(width - marginX, marginY),
                bottomRight = Point2D(width - marginX, height - marginY),
                bottomLeft = Point2D(marginX, height - marginY)
            )
        }

        fun createStandardTopDownQuad(outWidth: Float, outHeight: Float): FloatArray {
            return floatArrayOf(
                0f, 0f,
                outWidth, 0f,
                outWidth, outHeight,
                0f, outHeight
            )
        }
    }
}

/**
 * A historical point in the car's recorded 2D trajectory path.
 */
data class TrajectoryPoint(
    val point: Point2D,
    val timestamp: Long = System.currentTimeMillis(),
    val speed: Float = 0f,
    val heading: Float = 0f
)

/**
 * Real-time detection & tracking state of the RC car.
 */
data class TrackingResult(
    val isDetected: Boolean = false,
    val cameraPoint: Point2D = Point2D(0f, 0f),
    val topDownPoint: Point2D = Point2D(0f, 0f),
    val velocity: Point2D = Point2D(0f, 0f),
    val area: Float = 0f,
    val confidence: Float = 0f,
    val timestamp: Long = System.currentTimeMillis()
)

/**
 * HSV Color Range Configuration for Car Detection.
 */
data class HsvColorRange(
    val minH: Int = 0,   // 0 - 180 (OpenCV scale)
    val maxH: Int = 20,
    val minS: Int = 100, // 0 - 255
    val maxS: Int = 255,
    val minV: Int = 100, // 0 - 255
    val maxV: Int = 255,
    val name: String = "Red RC Car Marker"
) {
    companion object {
        val RED = HsvColorRange(minH = 0, maxH = 15, minS = 120, maxS = 255, minV = 100, maxV = 255, name = "Red")
        val GREEN = HsvColorRange(minH = 35, maxH = 85, minS = 80, maxS = 255, minV = 80, maxV = 255, name = "Green")
        val BLUE = HsvColorRange(minH = 95, maxH = 130, minS = 100, maxS = 255, minV = 80, maxV = 255, name = "Blue")
        val YELLOW = HsvColorRange(minH = 20, maxH = 35, minS = 100, maxS = 255, minV = 100, maxV = 255, name = "Yellow")
    }
}
