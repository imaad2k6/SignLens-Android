package com.signlens.app.ml

import android.content.Context
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.channels.FileChannel

class TfLiteSignPredictor(context: Context) {
    private var interpreter: Interpreter
    private val labels: List<String>

    init {
        // Load the model direct to ByteBuffer to avoid openFd() compression issues
        val modelBytes = context.assets.open("keypoint_classifier.tflite").use { it.readBytes() }
        val modelBuffer = java.nio.ByteBuffer.allocateDirect(modelBytes.size).apply {
            order(java.nio.ByteOrder.nativeOrder())
            put(modelBytes)
            rewind()
        }

        interpreter = Interpreter(modelBuffer)

        // Load labels safely filtering blanks
        labels = context.assets.open("keypoint_classifier_label.csv")
            .bufferedReader()
            .useLines { lines -> lines.filter { it.isNotBlank() }.toList() }
    }

    // Input is 42 float values (21 landmarks * 2 coordinates)
    fun predict(input: FloatArray): Pair<String, Float> {
        require(input.size == 42) { "Input must be 42 features" }

        // Output is probabilities for each label dynamically sized to avoid shape mismatch
        val outputShape = interpreter.getOutputTensor(0).shape()
        val numClasses = outputShape[1]
        val outputBuffer = Array(1) { FloatArray(numClasses) }

        interpreter.run(input, outputBuffer)

        val probabilities = outputBuffer[0]
        var maxIndex = 0
        var maxProp = probabilities[0]
        for (i in 1 until probabilities.size) {
            if (probabilities[i] > maxProp) {
                maxProp = probabilities[i]
                maxIndex = i
            }
        }

        return Pair(labels[maxIndex], maxProp)
    }

    fun close() {
        interpreter.close()
    }
}
