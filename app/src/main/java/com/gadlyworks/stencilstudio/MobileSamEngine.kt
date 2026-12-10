
package com.gadlyworks.stencilstudio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.nio.FloatBuffer

class MobileSamEngine(context: Context) {

    private val appContext = context.applicationContext
    private val environment = OrtEnvironment.getEnvironment()

    private var encoderSession: OrtSession? = null
    private var decoderSession: OrtSession? = null

    var isReady = false
        private set

    var status = "AI models not loaded"
        private set

    private fun readModel(name: String): ByteArray {
        return appContext.assets.open("ai/$name").use {
            it.readBytes()
        }
    }

    @Synchronized
    fun load(): Boolean {
        if (isReady) return true

        status = "Loading MobileSAM..."

        try {
            val options = OrtSession.SessionOptions()

            try {
                encoderSession = environment.createSession(
                    readModel("mobile_sam_image_encoder.onnx"),
                    options
                )

                decoderSession = environment.createSession(
                    readModel("sam_mask_decoder_single.onnx"),
                    options
                )
            } finally {
                options.close()
            }

            require(
                encoderSession!!.inputNames.contains("input_image")
            )

            val required = setOf(
                "image_embeddings",
                "point_coords",
                "point_labels",
                "mask_input",
                "has_mask_input",
                "orig_im_size"
            )

            require(
                decoderSession!!.inputNames.containsAll(required)
            )

            isReady = true
            status = "MobileSAM ready"
            return true

        } catch (e: Exception) {
            encoderSession?.close()
            decoderSession?.close()

            encoderSession = null
            decoderSession = null

            isReady = false
            status = "AI loading failed: ${e.message}"
            return false
        }
    }

    /**
     * Extracts the object inside a rectangle.
     *
     * Coordinates are measured on the original bitmap.
     * The returned bitmap has a transparent background.
     */
    @Synchronized
    fun extractWithBox(
        source: Bitmap,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float
    ): Bitmap {

        check(isReady) {
            "MobileSAM is not loaded. Call load() first."
        }

        require(source.width > 0 && source.height > 0)

        val x1 = left.coerceIn(0f, source.width.toFloat())
        val y1 = top.coerceIn(0f, source.height.toFloat())
        val x2 = right.coerceIn(0f, source.width.toFloat())
        val y2 = bottom.coerceIn(0f, source.height.toFloat())

        require(x2 > x1 && y2 > y1) {
            "Invalid selection rectangle"
        }

        val scale = minOf(
            1024f / source.width,
            1024f / source.height,
            1f
        )

        val resizedWidth = (source.width * scale)
            .toInt().coerceAtLeast(1)

        val resizedHeight = (source.height * scale)
            .toInt().coerceAtLeast(1)

        val resized = Bitmap.createScaledBitmap(
            source,
            resizedWidth,
            resizedHeight,
            true
        )

        try {
            val pixels = IntArray(
                resizedWidth * resizedHeight
            )

            resized.getPixels(
                pixels,
                0,
                resizedWidth,
                0,
                0,
                resizedWidth,
                resizedHeight
            )

            // Encoder input: RGB, 0..255, [H,W,3].
            val imageData = FloatArray(
                resizedWidth * resizedHeight * 3
            )

            var p = 0

            for (color in pixels) {
                imageData[p++] = Color.red(color).toFloat()
                imageData[p++] = Color.green(color).toFloat()
                imageData[p++] = Color.blue(color).toFloat()
            }

            val imageTensor = OnnxTensor.createTensor(
                environment,
                FloatBuffer.wrap(imageData),
                longArrayOf(
                    resizedHeight.toLong(),
                    resizedWidth.toLong(),
                    3L
                )
            )

            val embeddings = try {
                encoderSession!!.run(
                    mapOf("input_image" to imageTensor)
                ).use { result ->

                    val output = result
                        .get("image_embeddings")
                        .get() as OnnxTensor

                    val buffer = output.floatBuffer
                    FloatArray(buffer.remaining()).also {
                        buffer.get(it)
                    }
                }
            } finally {
                imageTensor.close()
            }

            // Rectangle coordinates in the resized 1024 frame.
            val coords = floatArrayOf(
                x1 * scale,
                y1 * scale,
                x2 * scale,
                y2 * scale
            )

            // SAM box-corner labels: 2 = top-left, 3 = bottom-right.
            val labels = floatArrayOf(2f, 3f)

            val zeroMask = FloatArray(256 * 256)

            val embeddingTensor = OnnxTensor.createTensor(
                environment,
                FloatBuffer.wrap(embeddings),
                longArrayOf(1, 256, 64, 64)
            )

            val coordsTensor = OnnxTensor.createTensor(
                environment,
                FloatBuffer.wrap(coords),
                longArrayOf(1, 2, 2)
            )

            val labelsTensor = OnnxTensor.createTensor(
                environment,
                FloatBuffer.wrap(labels),
                longArrayOf(1, 2)
            )

            val maskTensor = OnnxTensor.createTensor(
                environment,
                FloatBuffer.wrap(zeroMask),
                longArrayOf(1, 1, 256, 256)
            )

            val hasMaskTensor = OnnxTensor.createTensor(
                environment,
                FloatBuffer.wrap(floatArrayOf(0f)),
                longArrayOf(1)
            )

            val sizeTensor = OnnxTensor.createTensor(
                environment,
                FloatBuffer.wrap(
                    floatArrayOf(
                        resizedHeight.toFloat(),
                        resizedWidth.toFloat()
                    )
                ),
                longArrayOf(2)
            )

            val logits = try {
                decoderSession!!.run(
                    mapOf(
                        "image_embeddings" to embeddingTensor,
                        "point_coords" to coordsTensor,
                        "point_labels" to labelsTensor,
                        "mask_input" to maskTensor,
                        "has_mask_input" to hasMaskTensor,
                        "orig_im_size" to sizeTensor
                    )
                ).use { result ->

                    val output = result
                        .get("masks")
                        .get() as OnnxTensor

                    val buffer = output.floatBuffer

                    FloatArray(buffer.remaining()).also {
                        buffer.get(it)
                    }
                }
            } finally {
                embeddingTensor.close()
                coordsTensor.close()
                labelsTensor.close()
                maskTensor.close()
                hasMaskTensor.close()
                sizeTensor.close()
            }

            require(
                logits.size == resizedWidth * resizedHeight
            ) {
                "Unexpected mask dimensions: ${logits.size}"
            }

            // Apply the AI mask to the original-resolution image.
            val originalPixels = IntArray(
                source.width * source.height
            )

            source.getPixels(
                originalPixels,
                0,
                source.width,
                0,
                0,
                source.width,
                source.height
            )

            val outputPixels = IntArray(originalPixels.size)

            for (y in 0 until source.height) {
                val maskY = (
                    y.toFloat() * resizedHeight /
                    source.height
                ).toInt().coerceIn(0, resizedHeight - 1)

                for (x in 0 until source.width) {
                    val index = y * source.width + x

                    val maskX = (
                        x.toFloat() * resizedWidth /
                        source.width
                    ).toInt().coerceIn(0, resizedWidth - 1)

                    val keep = logits[
                        maskY * resizedWidth + maskX
                    ] > 0f

                    outputPixels[index] =
                        if (keep) {
                            originalPixels[index]
                        } else {
                            Color.TRANSPARENT
                        }
                }
            }

            return Bitmap.createBitmap(
                outputPixels,
                source.width,
                source.height,
                Bitmap.Config.ARGB_8888
            )

        } finally {
            if (!resized.isRecycled && resized !== source) {
                resized.recycle()
            }
        }
    }

    @Synchronized
    fun close() {
        encoderSession?.close()
        decoderSession?.close()

        encoderSession = null
        decoderSession = null

        isReady = false
        status = "AI models closed"
    }
}
