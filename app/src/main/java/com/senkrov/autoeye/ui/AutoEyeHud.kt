package com.senkrov.autoeye.ui

import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.senkrov.autoeye.AutoEyeViewModel
import com.senkrov.autoeye.R
import com.senkrov.autoeye.camera.RearCamera

@Composable
fun AutoEyeHud(
    hasCameraPermission: Boolean,
    status: AutoEyeViewModel.Status,
    detail: String,
    boxes: List<AutoEyeViewModel.Box>,
    onRequestCameraPermission: () -> Unit,
    onFrame: (androidx.camera.core.ImageProxy) -> Unit,
    onCameraFailed: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (!hasCameraPermission) {
        PermissionPrompt(onRequestCameraPermission, modifier)
        return
    }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val camera = remember(context) {
        RearCamera(context, onFrame = onFrame, onBindFailed = onCameraFailed)
    }
    DisposableEffect(camera) {
        onDispose { camera.shutdown() }
    }

    Box(modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { viewContext ->
                PreviewView(viewContext).apply {
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                }
            },
            update = { preview -> camera.bind(lifecycleOwner, preview) }
        )
        TrackOverlay(boxes = boxes, modifier = Modifier.fillMaxSize())
        Text(
            text = statusLine(status, detail, boxes.size),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .systemBarsPadding()
                .padding(top = 12.dp, start = 20.dp, end = 20.dp),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun PermissionPrompt(
    onRequestCameraPermission: () -> Unit,
    modifier: Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .systemBarsPadding()
            .padding(horizontal = 28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(R.string.hud_title),
            style = MaterialTheme.typography.headlineLarge,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            text = stringResource(R.string.hud_camera_needed),
            modifier = Modifier.padding(top = 28.dp),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        Button(
            onClick = onRequestCameraPermission,
            modifier = Modifier.padding(top = 16.dp)
        ) {
            Text(text = stringResource(R.string.hud_allow_camera))
        }
    }
}

@Composable
private fun statusLine(
    status: AutoEyeViewModel.Status,
    detail: String,
    boxCount: Int
): String {
    return when (status) {
        AutoEyeViewModel.Status.Starting -> stringResource(R.string.hud_starting)
        AutoEyeViewModel.Status.FetchingModel -> stringResource(R.string.hud_model_fetching)
        AutoEyeViewModel.Status.NeedsModel -> stringResource(R.string.hud_model_missing)
        AutoEyeViewModel.Status.CameraFailed -> stringResource(R.string.hud_camera_failed, detail)
        AutoEyeViewModel.Status.Live -> stringResource(R.string.hud_tracking, boxCount, detail)
    }
}
