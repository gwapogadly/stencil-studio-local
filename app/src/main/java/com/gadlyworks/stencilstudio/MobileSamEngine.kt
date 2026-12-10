
package com.gadlyworks.stencilstudio

import android.content.Context
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession

class MobileSamEngine(context: Context) {

    private val appContext = context.applicationContext
    private val environment = OrtEnvironment.getEnvironment()

    private var encoderSession: OrtSession? = null
    private var decoderSession: OrtSession? = null

    var isReady: Boolean = false
        private set

    var status: String = "AI models not loaded"
        private set

    private fun readModel(fileName: String): ByteArray {
        return appContext.assets.open("ai/$fileName").use {
            it.readBytes()
        }
    }

    @Synchronized
    fun load(): Boolean {

        if (isReady) return true

        status = "Loading MobileSAM models..."

        try {
            val encoderBytes = readModel(
                "mobile_sam_image_encoder.onnx"
            )

            val decoderBytes = readModel(
                "sam_mask_decoder_single.onnx"
            )

            val options = OrtSession.SessionOptions()

            try {
                encoderSession = environment.createSession(
                    encoderBytes,
                    options
                )

                decoderSession = environment.createSession(
                    decoderBytes,
                    options
                )
            } finally {
                options.close()
            }

            val encoderInputs =
                encoderSession!!.inputNames

            val decoderInputs =
                decoderSession!!.inputNames

            val decoderRequired = setOf(
                "image_embeddings",
                "point_coords",
                "point_labels",
                "mask_input",
                "has_mask_input",
                "orig_im_size"
            )

            require(
                encoderInputs.contains("input_image")
            ) {
                "Unexpected MobileSAM encoder input: $encoderInputs"
            }

            require(
                decoderInputs.containsAll(decoderRequired)
            ) {
                "Unexpected MobileSAM decoder inputs: $decoderInputs"
            }

            isReady = true
            status = "MobileSAM models loaded successfully"

            return true

        } catch (error: Exception) {

            encoderSession?.close()
            decoderSession?.close()

            encoderSession = null
            decoderSession = null

            isReady = false

            status = "AI loading failed: ${
                error.message ?: "Unknown error"
            }"

            return false
        }
    }

    fun getEncoderInputs(): Set<String> {
        return encoderSession?.inputNames ?: emptySet()
    }

    fun getEncoderOutputs(): Set<String> {
        return encoderSession?.outputNames ?: emptySet()
    }

    fun getDecoderInputs(): Set<String> {
        return decoderSession?.inputNames ?: emptySet()
    }

    fun getDecoderOutputs(): Set<String> {
        return decoderSession?.outputNames ?: emptySet()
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
