package com.visionrc.autonav.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import com.visionrc.autonav.databinding.ActivityMainBinding
import com.visionrc.autonav.domain.model.HsvColorRange
import com.visionrc.autonav.vision.CameraVisionAnalyzer
import com.visionrc.autonav.vision.PerspectiveTransform
import com.visionrc.autonav.vision.VisionEngineJNI
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    private val perspectiveTransform = PerspectiveTransform(topDownWidth = 1000f, topDownHeight = 1000f)
    private lateinit var cameraVisionAnalyzer: CameraVisionAnalyzer

    private lateinit var cameraExecutor: ExecutorService
    private var colorIndex = 0
    private val availableColors = listOf(
        HsvColorRange.RED,
        HsvColorRange.GREEN,
        HsvColorRange.BLUE,
        HsvColorRange.YELLOW
    )

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val cameraGranted = permissions[Manifest.permission.CAMERA] ?: false
        if (cameraGranted) {
            startCamera()
        } else {
            Toast.makeText(this, "Camera permission is required for vision tracking", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        cameraExecutor = Executors.newSingleThreadExecutor()

        setupUI()
        checkPermissionsAndStart()
    }

    private fun setupUI() {
        // Native Engine Status
        val isNative = VisionEngineJNI.isNativeAvailable()
        binding.tvNativeEngineStatus.text = if (isNative) {
            "C++ OpenCV JNI: Native Engine Active"
        } else {
            "C++ OpenCV JNI: Kotlin Fallback Mode"
        }

        // Setup Analyzer Callback
        cameraVisionAnalyzer = CameraVisionAnalyzer(perspectiveTransform) { tracking ->
            runOnUiThread {
                binding.trajectoryOverlay.updateCarTracking(tracking)

                if (tracking.isDetected) {
                    binding.tvTrackingCoords.text = "TopDown Pos: (${tracking.topDownPoint.x.toInt()}, ${tracking.topDownPoint.y.toInt()})"
                } else {
                    binding.tvTrackingCoords.text = "TopDown Pos: Searching..."
                }

                binding.tvTrajectoryPoints.text = "Path Points Traced: ${binding.trajectoryOverlay.currentCarTracking?.let { 0 } ?: 0}"
            }
        }

        // Overlay Calibration Callback
        binding.trajectoryOverlay.onCalibrationChanged = { quad ->
            perspectiveTransform.calibrate(quad)
        }

        // Mode 1: Calibrate IPM
        binding.btnModeCalibrate.setOnClickListener {
            binding.trajectoryOverlay.mode = TrajectoryOverlayView.OverlayMode.CALIBRATE_IPM
            Toast.makeText(this, "Drag 4 corner handles to calibrate track boundaries", Toast.LENGTH_SHORT).show()
        }

        // Mode 2: Live 2D Trajectory View
        binding.btnModeTopDown.setOnClickListener {
            if (!perspectiveTransform.isCalibrated) {
                // Calibrate with current quad automatically
                perspectiveTransform.calibrate(binding.trajectoryOverlay.calibrationQuad)
            }
            binding.trajectoryOverlay.mode = TrajectoryOverlayView.OverlayMode.TRACE_TRAJECTORY_MANUAL
            Toast.makeText(this, "Real-time 2D Bird's-Eye Trajectory view active", Toast.LENGTH_SHORT).show()
        }

        // Clear Trajectory Path
        binding.btnClearTrajectory.setOnClickListener {
            binding.trajectoryOverlay.clearTrajectory()
            Toast.makeText(this, "Trajectory path cleared", Toast.LENGTH_SHORT).show()
        }

        // Switch Marker Color
        binding.btnColorTarget.setOnClickListener {
            colorIndex = (colorIndex + 1) % availableColors.size
            val selected = availableColors[colorIndex]
            cameraVisionAnalyzer.activeColorRange = selected
            binding.btnColorTarget.text = "Color: ${selected.name}"
            Toast.makeText(this, "Tracking target color set to: ${selected.name}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun checkPermissionsAndStart() {
        val requiredPermissions = arrayOf(
            Manifest.permission.CAMERA,
            Manifest.permission.BLUETOOTH_CONNECT
        )

        val missing = requiredPermissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }

        if (missing.isEmpty()) {
            startCamera()
        } else {
            requestPermissionLauncher.launch(requiredPermissions)
        }
    }

    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)

        cameraProviderFuture.addListener({
            val cameraProvider: ProcessCameraProvider = cameraProviderFuture.get()

            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(binding.viewFinder.surfaceProvider)
            }

            val imageAnalysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .also {
                    it.setAnalyzer(cameraExecutor, cameraVisionAnalyzer)
                }

            val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA

            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    this,
                    cameraSelector,
                    preview,
                    imageAnalysis
                )

                // Initial IPM calibration
                binding.trajectoryOverlay.post {
                    perspectiveTransform.calibrate(binding.trajectoryOverlay.calibrationQuad)
                }
            } catch (e: Exception) {
                Log.e("MainActivity", "Camera binding failed: ${e.message}", e)
            }
        }, ContextCompat.getMainExecutor(this))
    }

    override fun onDestroy() {
        super.onDestroy()
        cameraExecutor.shutdown()
    }
}
