package com.signlens.app

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Brightness4
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.KeyboardBackspace
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SpaceBar
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material.icons.outlined.FlipCameraAndroid
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.signlens.app.camera.RecognitionAnalyzer
import com.signlens.app.ml.TfLiteSignPredictor
import com.signlens.app.model.SignLensUiState
import com.signlens.app.speech.TtsSpeaker
import com.signlens.app.ui.theme.SignLensTheme
import com.signlens.app.viewmodel.SignLensViewModel
import java.util.concurrent.Executors
import androidx.compose.material3.ExperimentalMaterial3Api


class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            var darkMode by rememberSaveable { mutableStateOf(false) }
            SignLensTheme(darkTheme = darkMode) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    SignLensHome(onToggleDarkMode = { darkMode = !darkMode })
                }
            }
        }
    }
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SignLensHome(
    onToggleDarkMode: () -> Unit,
    vm: SignLensViewModel = viewModel()
) {
    var isFrontCamera by rememberSaveable { mutableStateOf(true) }
    val uiState by vm.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val tts = remember(context) { TtsSpeaker(context) }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = vm::onCameraPermissionResult
    )

    DisposableEffect(Unit) {
        onDispose { tts.shutdown() }
    }

    LaunchedEffect(Unit) {
        vm.warmUp()
        permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("SignLens", fontWeight = FontWeight.SemiBold) },
                actions = {
                    IconButton(onClick = { isFrontCamera = !isFrontCamera }) {
                        Icon(Icons.Outlined.FlipCameraAndroid, contentDescription = "Toggle camera")
                    }
                    IconButton(onClick = onToggleDarkMode) {
                        Icon(Icons.Outlined.Brightness4, contentDescription = "Toggle dark mode")
                    }
                    IconButton(onClick = { vm.showSettings(true) }) {
                        Icon(Icons.Outlined.Settings, contentDescription = "Open settings")
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CameraPreviewCard(
                hasPermission = uiState.hasCameraPermission,
                isFrontCamera = isFrontCamera,
                onFrame = vm::onNewPrediction
            )
            LetterAndConfidenceCard(
                letter = uiState.detectedLetter,
                confidence = uiState.confidence,
                fps = uiState.fps
            )
            SessionInfoCard(uiState)
            AccumulatedTextCard(uiState = uiState)
            ActionButtons(
                onClear = vm::onClear,
                onSpeak = { tts.speak(uiState.accumulatedText) },
                onSpace = vm::onAddSpace,
                onTranslate = vm::onTranslate,
                onBackspace = vm::onBackspace
            )
        }
    }

    if (uiState.isSettingsVisible) {
        SettingsDialog(
            uiState = uiState,
            onDismiss = { vm.showSettings(false) },
            onLanguageChanged = vm::onTargetLanguageChanged,
            onHoldDurationChanged = vm::onHoldDurationChanged,
            onConfidenceThresholdChanged = vm::onConfidenceThresholdChanged
        )
    }
}

@Composable
private fun CameraPreviewCard(
    hasPermission: Boolean,
    isFrontCamera: Boolean,
    onFrame: (String, Float, Long) -> Unit
) {

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val executor = remember { Executors.newSingleThreadExecutor() }

    DisposableEffect(Unit) {
        onDispose { executor.shutdown() }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(280.dp),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        if (!hasPermission) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Camera permission is required to start recognition.")
            }
            return@Card
        }

        key(isFrontCamera) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = {
                    val previewView = PreviewView(it)
                    val cameraProviderFuture = ProcessCameraProvider.getInstance(it)
                    
                    val predictor = TfLiteSignPredictor(it)

                    cameraProviderFuture.addListener(
                        {
                            val cameraProvider = cameraProviderFuture.get()
                            val preview = Preview.Builder().build().also { builtPreview ->
                                builtPreview.surfaceProvider = previewView.surfaceProvider
                            }
                            val analysis = ImageAnalysis.Builder()
                                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                .build()
                            analysis.setAnalyzer(
                                executor,
                                RecognitionAnalyzer(it, predictor, onFrame))
                            cameraProvider.unbindAll()
                            
                            val cameraSelector = if (isFrontCamera) {
                                CameraSelector.DEFAULT_FRONT_CAMERA
                            } else {
                                CameraSelector.DEFAULT_BACK_CAMERA
                            }

                            cameraProvider.bindToLifecycle(
                                lifecycleOwner,
                                cameraSelector,
                                preview,
                                analysis
                            )
                        },
                        ContextCompat.getMainExecutor(it)
                    )
                    previewView
                }
            )
        }
    }
}

@Composable
private fun SessionInfoCard(uiState: SignLensUiState) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Language: ${uiState.targetLanguage}", style = MaterialTheme.typography.labelMedium)
            Text("Hold: ${uiState.holdDurationMs}ms", style = MaterialTheme.typography.labelMedium)
            Text("Threshold: ${"%.2f".format(uiState.confidenceThreshold)}", style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun LetterAndConfidenceCard(
    letter: String,
    confidence: Float,
    fps: Int
) {
    val pct = confidence * 100f
    val badgeColor = when {
        pct >= 80f -> Color(0xFF2E7D32)
        pct >= 50f -> Color(0xFFF9A825)
        else -> Color(0xFFC62828)
    }

    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Detected Letter", style = MaterialTheme.typography.labelLarge)
                Text(
                    text = letter,
                    fontSize = 72.sp,
                    lineHeight = 72.sp,
                    fontWeight = FontWeight.Bold
                )
                Text("FPS: $fps", style = MaterialTheme.typography.labelMedium)
            }
            Box(
                modifier = Modifier
                    .background(badgeColor, CircleShape)
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text("${"%.1f".format(pct)}%", color = Color.White)
            }
        }
    }
}

@Composable
private fun AccumulatedTextCard(uiState: SignLensUiState) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(132.dp),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            Text("Accumulated Text", style = MaterialTheme.typography.labelLarge)
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = if (uiState.accumulatedText.isBlank()) "Start signing to form words..." else uiState.accumulatedText,
                fontSize = 28.sp,
                fontWeight = FontWeight.Medium
            )
            if (uiState.translatedText.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = uiState.translatedText,
                    fontSize = 16.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ActionButtons(
    onClear: () -> Unit,
    onSpeak: () -> Unit,
    onSpace: () -> Unit,
    onTranslate: () -> Unit,
    onBackspace: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Button(
            modifier = Modifier.weight(1f),
            onClick = onSpeak,
            shape = RoundedCornerShape(14.dp)
        ) {
            Icon(Icons.Outlined.VolumeUp, contentDescription = "Speak")
            Spacer(modifier = Modifier.width(6.dp))
            Text("Speak")
        }
        FilledTonalButton(
            modifier = Modifier.weight(1f),
            onClick = onTranslate,
            shape = RoundedCornerShape(14.dp)
        ) {
            Icon(Icons.Outlined.Translate, contentDescription = "Translate")
            Spacer(modifier = Modifier.width(6.dp))
            Text("Translate")
        }
        OutlinedButton(
            modifier = Modifier.weight(1f),
            onClick = onClear,
            shape = RoundedCornerShape(14.dp)
        ) {
            Icon(Icons.Outlined.Delete, contentDescription = "Clear")
            Spacer(modifier = Modifier.width(6.dp))
            Text("Clear")
        }
    }
    Spacer(modifier = Modifier.height(8.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OutlinedButton(
            modifier = Modifier.weight(1f),
            onClick = onSpace,
            shape = RoundedCornerShape(14.dp)
        ) {
            Icon(Icons.Outlined.SpaceBar, contentDescription = "Space")
            Spacer(modifier = Modifier.width(6.dp))
            Text("Space")
        }
        OutlinedButton(
            modifier = Modifier.weight(1f),
            onClick = onBackspace,
            shape = RoundedCornerShape(14.dp)
        ) {
            Icon(Icons.Outlined.KeyboardBackspace, contentDescription = "Backspace")
            Spacer(modifier = Modifier.width(6.dp))
            Text("Backspace")
        }
    }
}

@Composable
private fun SettingsDialog(
    uiState: SignLensUiState,
    onDismiss: () -> Unit,
    onLanguageChanged: (String) -> Unit,
    onHoldDurationChanged: (Long) -> Unit,
    onConfidenceThresholdChanged: (Float) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        title = { Text("Recognition Settings") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Target Language: ${uiState.targetLanguage}")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onLanguageChanged("English") }) { Text("EN") }
                    Button(onClick = { onLanguageChanged("Hindi") }) { Text("HI") }
                    Button(onClick = { onLanguageChanged("Telugu") }) { Text("TE") }
                }

                Text("Hold Duration: ${uiState.holdDurationMs} ms")
                Slider(
                    value = uiState.holdDurationMs.toFloat(),
                    onValueChange = { onHoldDurationChanged(it.toLong()) },
                    valueRange = 700f..2200f
                )

                Text("Confidence Threshold: ${"%.2f".format(uiState.confidenceThreshold)}")
                Slider(
                    value = uiState.confidenceThreshold,
                    onValueChange = onConfidenceThresholdChanged,
                    valueRange = 0.30f..0.95f
                )
            }
        }
    )
}
