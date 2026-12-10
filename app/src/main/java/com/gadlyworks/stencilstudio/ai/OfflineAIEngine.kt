package com.gadlyworks.stencilstudio.ai

import android.content.Context
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

object OfflineAIEngine {

    private const val MODEL_PATH = "ai/stencil_segmenter.tflite"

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
            val buffer = loadModel(context)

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
                message = "Offline AI model loaded successfully.",
                inputShapes = inputs,
                outputShapes = outputs
            )

        } catch (e: IOException) {
            ModelStatus(
                ready = false,
                message = "AI model not found. Add $MODEL_PATH to app assets."
            )
        } catch (e: Exception) {
            ModelStatus(
                ready = false,
                message = "AI initialization failed: ${e.message}"
            )
        }
    }

    private fun loadModel(context: Context): ByteBuffer {
        val descriptor = context.assets.openFd(MODEL_PATH)

        FileInputStream(descriptor.fileDescriptor).use { input ->
            val channel = input.channel

            return channel.map(
                FileChannel.MapMode.READ_ONLY,
                descriptor.startOffset,
                descriptor.declaredLength
            ).order(ByteOrder.nativeOrder())
        }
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
