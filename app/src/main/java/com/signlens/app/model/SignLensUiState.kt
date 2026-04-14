package com.signlens.app.model

data class SignLensUiState(
    val hasCameraPermission: Boolean = false,
    val detectedLetter: String = "-",
    val confidence: Float = 0f,
    val accumulatedText: String = "",
    val translatedText: String = "",
    val targetLanguage: String = "English",
    val holdDurationMs: Long = 1200L,
    val confidenceThreshold: Float = 0.65f,
    val fps: Int = 0,
    val isSettingsVisible: Boolean = false
)
