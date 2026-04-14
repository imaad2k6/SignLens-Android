package com.signlens.app.camera

import android.content.Context
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.signlens.app.ml.TfLiteSignPredictor
import java.io.File
import java.io.FileWriter
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.graphics.YuvImage
import java.io.ByteArrayOutputStream
import android.util.Log

class RecognitionAnalyzer(
    private val context: Context,
    private val predictor: TfLiteSignPredictor,
    private val onFrame: (String, Float, Long) -> Unit
) : ImageAnalysis.Analyzer {
    private val helper = HandLandmarkerHelper(context)

    override fun analyze(imageProxy: ImageProxy) {

        val bitmap = imageProxyToBitmap(imageProxy)
        val result = helper.detect(bitmap)

        if (result != null && result.landmarks().isNotEmpty()) {

            val landmarks = result.landmarks()[0]
            val imageWidth = bitmap.width
            val imageHeight = bitmap.height

            // Step 1: To absolute coordinates
            val landmarkPoints = mutableListOf<Pair<Int, Int>>()
            for (lm in landmarks) {
                val x = (lm.x() * imageWidth).toInt().coerceIn(0, imageWidth - 1)
                val y = (lm.y() * imageHeight).toInt().coerceIn(0, imageHeight - 1)
                landmarkPoints.add(Pair(x, y))
            }

            // Step 2: To relative coordinates
            val baseX = landmarkPoints[0].first
            val baseY = landmarkPoints[0].second

            val relativePathLandmarks = mutableListOf<Float>()
            for (point in landmarkPoints) {
                relativePathLandmarks.add((point.first - baseX).toFloat())
                relativePathLandmarks.add((point.second - baseY).toFloat())
            }

            // Step 3: Normalization
            var maxValue = 0.0f
            for (value in relativePathLandmarks) {
                if (kotlin.math.abs(value) > maxValue) {
                    maxValue = kotlin.math.abs(value)
                }
            }
            
            val normalizedLandmarks = FloatArray(relativePathLandmarks.size)
            for (i in relativePathLandmarks.indices) {
                normalizedLandmarks[i] = if (maxValue > 0.0f) relativePathLandmarks[i] / maxValue else 0.0f
            }

            if (normalizedLandmarks.size == 42) {
                val (letter, confidence) = predictor.predict(normalizedLandmarks)
                onFrame(letter, confidence, System.currentTimeMillis())
            } else {
                Log.e("RecognitionAnalyzer", "Expected 42 features but got ${normalizedLandmarks.size}")
            }
        }

        imageProxy.close()
    }
}

private fun imageProxyToBitmap(image: ImageProxy): Bitmap {
    val yBuffer = image.planes[0].buffer
    val uBuffer = image.planes[1].buffer
    val vBuffer = image.planes[2].buffer

    val ySize = yBuffer.remaining()
    val uSize = uBuffer.remaining()
    val vSize = vBuffer.remaining()

    val nv21 = ByteArray(ySize + uSize + vSize)

    yBuffer.get(nv21, 0, ySize)
    vBuffer.get(nv21, ySize, vSize)
    uBuffer.get(nv21, ySize + vSize, uSize)

    val yuvImage = YuvImage(nv21, ImageFormat.NV21, image.width, image.height, null)
    val out = ByteArrayOutputStream()
    yuvImage.compressToJpeg(
        android.graphics.Rect(0, 0, image.width, image.height),
        100,
        out
    )

    val imageBytes = out.toByteArray()

    return android.graphics.BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
}
