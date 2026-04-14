package com.signlens.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.signlens.app.model.SignLensUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class SignLensViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(SignLensUiState())
    val uiState: StateFlow<SignLensUiState> = _uiState.asStateFlow()

    private var currentStableLetter: String? = null
    private var stableLetterSinceMs: Long = 0L
    private var fpsWindowStartMs: Long = 0L
    private var framesInWindow: Int = 0

    fun onCameraPermissionResult(granted: Boolean) {
        _uiState.value = _uiState.value.copy(hasCameraPermission = granted)
    }

    fun onNewPrediction(letter: String, confidence: Float, timestampMs: Long) {
        updateFps(timestampMs)

        _uiState.value = _uiState.value.copy(
            detectedLetter = letter,
            confidence = confidence
        )

        val state = _uiState.value
        if (confidence < state.confidenceThreshold || letter == "-") {
            currentStableLetter = null
            stableLetterSinceMs = 0L
            return
        }

        if (currentStableLetter != letter) {
            currentStableLetter = letter
            stableLetterSinceMs = timestampMs
            return
        }

        if (timestampMs - stableLetterSinceMs >= state.holdDurationMs) {
            appendLetter(letter)
            stableLetterSinceMs = timestampMs + 300L
        }
    }

    private fun updateFps(nowMs: Long) {
        if (fpsWindowStartMs == 0L) fpsWindowStartMs = nowMs
        framesInWindow++
        val elapsed = nowMs - fpsWindowStartMs
        if (elapsed >= 1000L) {
            _uiState.value = _uiState.value.copy(fps = (framesInWindow * 1000L / elapsed).toInt())
            fpsWindowStartMs = nowMs
            framesInWindow = 0
        }
    }

    private fun appendLetter(letter: String) {
        val oldText = _uiState.value.accumulatedText
        _uiState.value = _uiState.value.copy(accumulatedText = oldText + letter)
    }

    fun onClear() {
        _uiState.value = _uiState.value.copy(accumulatedText = "", translatedText = "")
    }

    fun onBackspace() {
        val text = _uiState.value.accumulatedText
        if (text.isNotEmpty()) {
            _uiState.value = _uiState.value.copy(accumulatedText = text.dropLast(1))
        }
    }

    fun onAddSpace() {
        val text = _uiState.value.accumulatedText
        if (text.isNotBlank() && !text.endsWith(" ")) {
            _uiState.value = _uiState.value.copy(accumulatedText = "$text ")
        }
    }

    fun onTranslate() {
        val state = _uiState.value
        val translated = when (state.targetLanguage) {
            "Hindi" -> "Hindi: ${state.accumulatedText}"
            "Telugu" -> "Telugu: ${state.accumulatedText}"
            else -> state.accumulatedText
        }
        _uiState.value = state.copy(translatedText = translated)
    }

    fun onTargetLanguageChanged(language: String) {
        _uiState.value = _uiState.value.copy(targetLanguage = language)
    }

    fun onHoldDurationChanged(valueMs: Long) {
        _uiState.value = _uiState.value.copy(holdDurationMs = valueMs)
    }

    fun onConfidenceThresholdChanged(value: Float) {
        _uiState.value = _uiState.value.copy(confidenceThreshold = value.coerceIn(0.3f, 0.95f))
    }

    fun showSettings(show: Boolean) {
        _uiState.value = _uiState.value.copy(isSettingsVisible = show)
    }

    fun warmUp() {
        viewModelScope.launch { }
    }
}
