package com.senkrov.autoeye

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.senkrov.autoeye.ui.AutoEyeHud
import com.senkrov.autoeye.ui.theme.AutoEyeTheme

class MainActivity : ComponentActivity() {
    private val viewModel: AutoEyeViewModel by viewModels()
    private var hasCameraPermission by mutableStateOf(false)

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        hasCameraPermission = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        setContent {
            val status by viewModel.status.collectAsStateWithLifecycle()
            val detail by viewModel.detail.collectAsStateWithLifecycle()
            val boxes by viewModel.boxes.collectAsStateWithLifecycle()
            AutoEyeTheme {
                AutoEyeHud(
                    hasCameraPermission = hasCameraPermission,
                    status = status,
                    detail = detail,
                    boxes = boxes,
                    onRequestCameraPermission = {
                        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                    },
                    onFrame = viewModel::onFrame,
                    onCameraFailed = viewModel::onCameraFailed
                )
            }
        }
    }
}
