package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.camera.AppearanceStore
import com.example.camera.PoseTargetAnalyzer
import java.util.concurrent.Executors
import kotlinx.coroutines.delay

/** Full screen: scan yourself (front camera + 5 s timer) or let a friend use the back camera. */
@Composable
fun SelfScan(onScanned: (String) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var front by remember { mutableStateOf(true) }
    var countdown by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf("Poora shareer beech me rakhein, phir Scan dabayein") }
    val analyzer = remember { PoseTargetAnalyzer {} }
    val executor = remember { Executors.newSingleThreadExecutor() }
    val preview = remember { PreviewView(context) }
    val allowed = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED

    DisposableEffect(front) {
        val future = ProcessCameraProvider.getInstance(context)
        var active = true
        future.addListener({
            if (active && allowed) runCatching {
                val provider = future.get()
                val view = Preview.Builder().build().also { it.setSurfaceProvider(preview.surfaceProvider) }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build().also { it.setAnalyzer(executor, analyzer) }
                val lens = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                provider.unbindAll()
                provider.bindToLifecycle(owner, lens, view, analysis)
            }.onFailure { message = "Camera nahi khula" }
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            active = false
            if (future.isDone) runCatching { future.get().unbindAll() }
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            analyzer.close()
            executor.shutdown()
        }
    }
    LaunchedEffect(countdown) {
        if (countdown > 0) {
            delay(1000)
            if (countdown == 1) {
                val data = AppearanceStore.capture()
                if (data != null) {
                    onScanned(data)
                    onClose()
                } else {
                    message = "Scan nahi hua, beech me khade hokar dobara try karein"
                }
            }
            countdown--
        }
    }

    Box(Modifier.fillMaxSize().onSizeChanged { analyzer.updateViewportSize(it.width.toFloat(), it.height.toFloat()) }) {
        AndroidView(factory = { preview }, modifier = Modifier.fillMaxSize())
        Text("+", color = Color.White, modifier = Modifier.align(Alignment.Center))
        Column(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                if (!allowed) "Pehle camera permission dein" else if (countdown > 0) "$countdown" else message,
                color = Color.White
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { countdown = 5 }, enabled = allowed && countdown == 0) { Text("Scan") }
                Button(onClick = { front = !front }, enabled = countdown == 0) { Text("Camera badlein") }
                Button(onClick = onClose) { Text("Band") }
            }
        }
    }
}
