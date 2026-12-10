
package com.gadlyworks.stencilstudio.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

object OfflineAIEngine {

    private const val MODEL_PATH =
        "ai/selfie_segmenter.tflite"

    private const val MODEL_SIZE = 256

    private var interpreter: Interpreter? = null

    data class ModelStatus(
        val ready: Boolean,
        val message: String,
        val inputShapes: List<IntArray> = emptyList(),
        val outputShapes: List<IntArray> = emptyList()
    )

    @Synchronized
    fun initialize(context: Context): ModelStatus {
        close()

        return try {
            val buffer = context.assets.openFd(MODEL_PATH).use {
                descriptor ->
                FileInputStream(descriptor.fileDescriptor).use {
                    stream ->
                    stream.channel.map(
                        FileChannel.MapMode.READ_ONLY,
                        descriptor.startOffset,
                        descriptor.declaredLength
                    ).order(ByteOrder.nativeOrder())
                }
            }

            val options = Interpreter.Options().apply {
                setNumThreads(4)
            }

            val model = Interpreter(buffer, options)

            interpreter = model

            val inputs = (0 until model.inputTensorCount).map {
                model.getInputTensor(it).shape()
            }

            val outputs = (0 until model.outputTensorCount).map {
                model.getOutputTensor(it).shape()
            }

            ModelStatus(
                ready = true,
                message = "Offline AI model loaded.",
                inputShapes = inputs,
                outputShapes = outputs
            )

        } catch (e: Exception) {
            close()

            ModelStatus(
                ready = false,
                message = "AI loading failed: ${e.message}"
            )
        }
    }

    /**
     * Removes the background around a person.
     *
     * Run this function on a background thread.
     * Returns a bitmap with a transparent background.
     */
    @Synchronized
    fun removePersonBackground(
        source: Bitmap,
        threshold: Float = 0.45f
    ): Bitmap {

        val model = interpreter
            ?: throw IllegalStateException(
                "AI model is not initialized."
            )

        require(
            model.inputTensorCount == 1 &&
            model.outputTensorCount == 1
        ) {
            "Unexpected AI model tensor count."
        }

        val inputShape = model.getInputTensor(0).shape()
        val outputShape = model.getOutputTensor(0).shape()

        require(
            inputShape.contentEquals(intArrayOf(1, 256, 256, 3)) &&
            outputShape.contentEquals(intArrayOf(1, 256, 256, 1))
        ) {
            "AI model has unexpected input or output dimensions."
        }

        val resized = Bitmap.createScaledBitmap(
            source,
            MODEL_SIZE,
            MODEL_SIZE,
            true
        )

        val input = ByteBuffer.allocateDirect(
            MODEL_SIZE * MODEL_SIZE * 3 * 4
        ).order(ByteOrder.nativeOrder())

        val pixels = IntArray(MODEL_SIZE * MODEL_SIZE)

        resized.getPixels(
            pixels,
            0,
            MODEL_SIZE,
            0,
            0,
            MODEL_SIZE,
            MODEL_SIZE
        )

        for (pixel in pixels) {
            input.putFloat(Color.red(pixel) / 255f)
            input.putFloat(Color.green(pixel) / 255f)
            input.putFloat(Color.blue(pixel) / 255f)
        }

        input.rewind()

        val output = Array(1) {
            Array(MODEL_SIZE) {
                Array(MODEL_SIZE) {
                    FloatArray(1)
                }
            }
        }

        model.run(input, output)

        val width = source.width
        val height = source.height

        val sourcePixels = IntArray(width * height)

        source.getPixels(
            sourcePixels,
            0,
            width,
            0,
            0,
            width,
            height
        )

        val resultPixels = IntArray(width * height)

        val safeThreshold = threshold.coerceIn(0.05f, 0.95f)

        for (y in 0 until height) {
            val modelY = (
                y.toFloat() * MODEL_SIZE / height
            ).toInt().coerceIn(0, MODEL_SIZE - 1)

            for (x in 0 until width) {
                val modelX = (
                    x.toFloat() * MODEL_SIZE / width
                ).toInt().coerceIn(0, MODEL_SIZE - 1)

                val confidence =
                    output[0][modelY][modelX][0]
                        .coerceIn(0f, 1f)

                val alpha = (
                    (confidence - (safeThreshold - 0.12f)) /
                    0.24f * 255f
                ).toInt().coerceIn(0, 255)

                val original = sourcePixels[y * width + x]

                resultPixels[y * width + x] =
                    Color.argb(
                        alpha,
                        Color.red(original),
                        Color.green(original),
                        Color.blue(original)
                    )
            }
        }

        resized.recycle()

        return Bitmap.createBitmap(
            resultPixels,
            width,
            height,
            Bitmap.Config.ARGB_8888
        )
    }

    @Synchronized
    fun isReady(): Boolean {
        return interpreter != null
    }

    @Synchronized
    fun close() {
        interpreter?.close()
        interpreter = null
    }
}
