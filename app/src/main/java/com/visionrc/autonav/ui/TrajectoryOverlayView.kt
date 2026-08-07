package com.visionrc.autonav.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.visionrc.autonav.domain.model.CalibrationQuad
import com.visionrc.autonav.domain.model.Point2D
import com.visionrc.autonav.domain.model.TrackingResult
import com.visionrc.autonav.domain.model.TrajectoryPoint
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Interactive Touch Canvas Overlay View.
 * Renders IPM 4-Corner Calibration Handles, 2D Top-Down Bird's-Eye Grid,
 * Live Car Position Marker, and Real-Time Trajectory Path Tracing.
 */
class TrajectoryOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    enum class OverlayMode {
        CALIBRATE_IPM,             // Mode 1: Touch and drag 4 corner handles on camera preview
        TRACE_TRAJECTORY_MANUAL,    // Mode 2: Live 2D top-down view tracing manually driven car
        DRAW_TARGET_PATH            // Mode 3: Touch draw target trajectory for auto navigation
    }

    var mode: OverlayMode = OverlayMode.CALIBRATE_IPM
        set(value) {
            field = value
            invalidate()
        }

    var calibrationQuad: CalibrationQuad = CalibrationQuad(
        topLeft = Point2D(150f, 150f),
        topRight = Point2D(650f, 150f),
        bottomRight = Point2D(650f, 500f),
        bottomLeft = Point2D(150f, 500f)
    )

    private val recordedTrajectory = mutableListOf<TrajectoryPoint>()
    private val userTargetPath = mutableListOf<Point2D>()

    var currentCarTracking: TrackingResult? = null
    var isTracingActive: Boolean = true

    // Callbacks
    var onCalibrationChanged: ((CalibrationQuad) -> Unit)? = null
    var onTargetPathChanged: ((List<Point2D>) -> Unit)? = null

    // Touch handle selection for IPM
    private var activeHandleIndex = -1
    private val handleRadius = 40f

    // Visual Paints
    private val quadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.CYAN
        strokeWidth = 5f
        style = Paint.Style.STROKE
    }

    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.YELLOW
        style = Paint.Style.FILL
    }

    private val handleTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        textSize = 30f
        textAlign = Paint.Align.CENTER
    }

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(80, 0, 255, 128)
        strokeWidth = 2f
        style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(10f, 10f), 0f)
    }

    private val trajectoryPathPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.GREEN
        strokeWidth = 8f
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val targetPathPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.MAGENTA
        strokeWidth = 6f
        style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(15f, 15f), 0f)
    }

    private val carMarkerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.RED
        style = Paint.Style.FILL
    }

    private val carVectorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.YELLOW
        strokeWidth = 6f
        style = Paint.Style.STROKE
    }

    private val hudTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 36f
        setShadowLayer(4f, 2f, 2f, Color.BLACK)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (oldw == 0 && oldh == 0) {
            // Initialize default quad centered on screen
            calibrationQuad = CalibrationQuad.createDefault(w.toFloat(), h.toFloat())
            onCalibrationChanged?.invoke(calibrationQuad)
        }
    }

    fun updateCarTracking(tracking: TrackingResult, topDownWidth: Float = 1000f, topDownHeight: Float = 1000f) {
        currentCarTracking = tracking
        if (tracking.isDetected && isTracingActive) {
            // Scale top-down (0..1000) coordinate to view bounds for rendering
            val viewX = (tracking.topDownPoint.x / topDownWidth) * width
            val viewY = (tracking.topDownPoint.y / topDownHeight) * height

            val speed = tracking.velocity.distanceTo(Point2D(0f, 0f))
            val heading = atan2(tracking.velocity.y, tracking.velocity.x)

            val point = TrajectoryPoint(Point2D(viewX, viewY), speed = speed, heading = heading)

            // Avoid adding duplicate identical points
            if (recordedTrajectory.isEmpty() || recordedTrajectory.last().point.distanceTo(point.point) > 5f) {
                recordedTrajectory.add(point)
            }
        }
        postInvalidateOnAnimation()
    }

    fun clearTrajectory() {
        recordedTrajectory.clear()
        invalidate()
    }

    fun clearTargetPath() {
        userTargetPath.clear()
        onTargetPathChanged?.invoke(userTargetPath)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        when (mode) {
            OverlayMode.CALIBRATE_IPM -> drawCalibrationMode(canvas)
            OverlayMode.TRACE_TRAJECTORY_MANUAL -> drawTopDownTrajectoryMode(canvas)
            OverlayMode.DRAW_TARGET_PATH -> drawTargetPathMode(canvas)
        }

        drawHUDInfo(canvas)
    }

    private fun drawCalibrationMode(canvas: Canvas) {
        val q = calibrationQuad

        // Draw quad polygon lines
        val path = Path().apply {
            moveTo(q.topLeft.x, q.topLeft.y)
            lineTo(q.topRight.x, q.topRight.y)
            lineTo(q.bottomRight.x, q.bottomRight.y)
            lineTo(q.bottomLeft.x, q.bottomLeft.y)
            close()
        }
        canvas.drawPath(path, quadPaint)

        // Draw 4 interactive corner handles
        val handles = arrayOf(q.topLeft, q.topRight, q.bottomRight, q.bottomLeft)
        val labels = arrayOf("TL", "TR", "BR", "BL")

        for (i in handles.indices) {
            val p = handles[i]
            handlePaint.color = if (i == activeHandleIndex) Color.GREEN else Color.YELLOW
            canvas.drawCircle(p.x, p.y, handleRadius, handlePaint)
            canvas.drawText(labels[i], p.x, p.y + 10f, handleTextPaint)
        }

        // Draw current detected car in camera space
        currentCarTracking?.let { tracking ->
            if (tracking.isDetected) {
                canvas.drawCircle(tracking.cameraPoint.x, tracking.cameraPoint.y, 20f, carMarkerPaint)
            }
        }
    }

    private fun drawTopDownTrajectoryMode(canvas: Canvas) {
        // Draw 2D top-down grid mesh
        val gridStep = width / 10f
        for (i in 0..10) {
            val x = i * gridStep
            canvas.drawLine(x, 0f, x, height.toFloat(), gridPaint)
            val y = i * (height / 10f)
            canvas.drawLine(0f, y, width.toFloat(), y, gridPaint)
        }

        // Draw target path if drawn by user
        if (userTargetPath.size > 1) {
            val tPath = Path().apply {
                moveTo(userTargetPath[0].x, userTargetPath[0].y)
                for (i in 1 until userTargetPath.size) {
                    lineTo(userTargetPath[i].x, userTargetPath[i].y)
                }
            }
            canvas.drawPath(tPath, targetPathPaint)
        }

        // Draw recorded live car trajectory
        if (recordedTrajectory.size > 1) {
            val trajPath = Path().apply {
                moveTo(recordedTrajectory[0].point.x, recordedTrajectory[0].point.y)
                for (i in 1 until recordedTrajectory.size) {
                    lineTo(recordedTrajectory[i].point.x, recordedTrajectory[i].point.y)
                }
            }
            canvas.drawPath(trajPath, trajectoryPathPaint)
        }

        // Draw current car position and velocity heading arrow
        currentCarTracking?.let { tracking ->
            if (tracking.isDetected) {
                val cx = (tracking.topDownPoint.x / 1000f) * width
                val cy = (tracking.topDownPoint.y / 1000f) * height

                // Draw car position circle
                canvas.drawCircle(cx, cy, 18f, carMarkerPaint)

                // Velocity vector arrow
                val heading = atan2(tracking.velocity.y, tracking.velocity.x)
                val arrowLen = 60f
                val arrowX = cx + arrowLen * cos(heading)
                val arrowY = cy + arrowLen * sin(heading)
                canvas.drawLine(cx, cy, arrowX, arrowY, carVectorPaint)
            }
        }
    }

    private fun drawTargetPathMode(canvas: Canvas) {
        drawTopDownTrajectoryMode(canvas)
    }

    private fun drawHUDInfo(canvas: Canvas) {
        val modeStr = when (mode) {
            OverlayMode.CALIBRATE_IPM -> "MODE: IPM Corner Calibration (Drag handles)"
            OverlayMode.TRACE_TRAJECTORY_MANUAL -> "MODE: Real-Time 2D Trajectory Tracing"
            OverlayMode.DRAW_TARGET_PATH -> "MODE: Draw Target Trajectory (Touch canvas)"
        }

        canvas.drawText(modeStr, 40f, 60f, hudTextPaint)

        val trackStatus = if (currentCarTracking?.isDetected == true) {
            "Car Detected | (x, y) TopDown: (${currentCarTracking!!.topDownPoint.x.toInt()}, ${currentCarTracking!!.topDownPoint.y.toInt()})"
        } else {
            "Searching RC Car..."
        }
        canvas.drawText(trackStatus, 40f, 110f, hudTextPaint)

        val countStr = "Points Traced: ${recordedTrajectory.size}"
        canvas.drawText(countStr, 40f, 160f, hudTextPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y

        when (mode) {
            OverlayMode.CALIBRATE_IPM -> handleTouchCalibration(event, x, y)
            OverlayMode.DRAW_TARGET_PATH -> handleTouchDrawTarget(event, x, y)
            OverlayMode.TRACE_TRAJECTORY_MANUAL -> return super.onTouchEvent(event)
        }
        return true
    }

    private fun handleTouchCalibration(event: MotionEvent, x: Float, y: Float) {
        val q = calibrationQuad
        val handles = arrayOf(q.topLeft, q.topRight, q.bottomRight, q.bottomLeft)

        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                activeHandleIndex = -1
                for (i in handles.indices) {
                    if (handles[i].distanceTo(Point2D(x, y)) < handleRadius * 1.8f) {
                        activeHandleIndex = i
                        break
                    }
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (activeHandleIndex != -1) {
                    val p = Point2D(x.coerceIn(0f, width.toFloat()), y.coerceIn(0f, height.toFloat()))
                    when (activeHandleIndex) {
                        0 -> q.topLeft = p
                        1 -> q.topRight = p
                        2 -> q.bottomRight = p
                        3 -> q.bottomLeft = p
                    }
                    onCalibrationChanged?.invoke(q)
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                activeHandleIndex = -1
                invalidate()
            }
        }
    }

    private fun handleTouchDrawTarget(event: MotionEvent, x: Float, y: Float) {
        when (event.action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                val pt = Point2D(x, y)
                if (userTargetPath.isEmpty() || userTargetPath.last().distanceTo(pt) > 15f) {
                    userTargetPath.add(pt)
                    onTargetPathChanged?.invoke(userTargetPath)
                    invalidate()
                }
            }
        }
    }
}
