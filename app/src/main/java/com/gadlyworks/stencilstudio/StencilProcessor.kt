
package com.gadlyworks.stencilstudio

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

object StencilProcessor {

    enum class Mode {
        LINE,
        FINE,
        DOTS,
        HATCH,
        BROKEN
    }

    data class Settings(
        val lineThickness: Float = 1.5f,
        val contrast: Float = 1.0f,
        val sharpness: Float = 1.0f,
        val shadingIntensity: Float = 1.0f,
        val lineColor: Int = Color.BLACK
    )

    fun process(
        source: Bitmap,
        mode: Mode,
        settings: Settings = Settings()
    ): Bitmap {

        val maxWidth = 1200

        val scale = min(
            1f,
            maxWidth.toFloat() / source.width
        )

        val width = max(1, (source.width * scale).toInt())
        val height = max(1, (source.height * scale).toInt())

        val input = Bitmap.createScaledBitmap(
            source,
            width,
            height,
            true
        )

        val pixels = IntArray(width * height)

        input.getPixels(
            pixels,
            0,
            width,
            0,
            0,
            width,
            height
        )

        // Convert to grayscale and apply contrast.
        val gray = IntArray(pixels.size)

        val contrast = settings.contrast.coerceIn(0.5f, 2f)

        for (i in pixels.indices) {

            val c = pixels[i]

            val originalGray = (
                Color.red(c) * 0.299f +
                Color.green(c) * 0.587f +
                Color.blue(c) * 0.114f
            )

            val adjusted = (
                (originalGray - 128f) * contrast + 128f
            ).toInt()

            gray[i] = adjusted.coerceIn(0, 255)
        }

        val output = Bitmap.createBitmap(
            width,
            height,
            Bitmap.Config.ARGB_8888
        )

        val canvas = Canvas(output)
        canvas.drawColor(Color.WHITE)

        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = settings.lineColor
            style = Paint.Style.FILL
        }

        val shadingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = settings.lineColor
            style = Paint.Style.FILL
        }

        val thickness = settings.lineThickness.coerceIn(0.5f, 6f)
        val sharpness = settings.sharpness.coerceIn(0.5f, 2f)
        val shading = settings.shadingIntensity.coerceIn(0f, 2f)

        // Sobel edge detection.
        val edgeThreshold = 340f / sharpness

        for (y in 1 until height - 1) {

            for (x in 1 until width - 1) {

                val i = y * width + x

                val gx =
                    -gray[i - width - 1] +
                    gray[i - width + 1] -
                    2 * gray[i - 1] +
                    2 * gray[i + 1] -
                    gray[i + width - 1] +
                    gray[i + width + 1]

                val gy =
                    -gray[i - width - 1] -
                    2 * gray[i - width] -
                    gray[i - width + 1] +
                    gray[i + width - 1] +
                    2 * gray[i + width] +
                    gray[i + width + 1]

                val edge = abs(gx) + abs(gy)

                if (edge > edgeThreshold) {

                    val radius = when (mode) {
                        Mode.FINE -> max(0.35f, thickness * 0.35f)
                        else -> thickness * 0.5f
                    }

                    canvas.drawCircle(
                        x.toFloat(),
                        y.toFloat(),
                        radius,
                        linePaint
                    )
                }
            }
        }

        // Shading effects.
        when (mode) {

            Mode.LINE, Mode.FINE -> {
                // Outline-only effects.
            }

            Mode.DOTS -> {

                val spacing = 7

                for (y in 2 until height - 2 step spacing) {

                    for (x in 2 until width - 2 step spacing) {

                        val darkness = 255 - gray[y * width + x]

                        val threshold = (
                            185f - shading * 65f
                        ).toInt().coerceIn(45, 240)

                        if (darkness > threshold) {

                            val radius = (
                                0.45f +
                                (darkness / 255f) *
                                1.5f * shading
                            ).coerceIn(0.4f, 2.8f)

                            canvas.drawCircle(
                                x.toFloat(),
                                y.toFloat(),
                                radius,
                                shadingPaint
                            )
                        }
                    }
                }
            }

            Mode.HATCH -> {

                val spacing = 8

                for (y in 0 until height step spacing) {

                    for (x in 0 until width step spacing) {

                        val darkness = 255 - gray[y * width + x]

                        val threshold = (
                            175f - shading * 45f
                        ).toInt().coerceIn(45, 230)

                        if (darkness > threshold) {

                            shadingPaint.strokeWidth =
                                max(0.6f, thickness * 0.65f)

                            shadingPaint.style = Paint.Style.STROKE

                            canvas.drawLine(
                                x.toFloat(),
                                y.toFloat(),
                                x + 5f,
                                y - 5f,
                                shadingPaint
                            )
                        }

                        if (darkness > threshold + 45) {

                            canvas.drawLine(
                                x.toFloat(),
                                y.toFloat(),
                                x + 5f,
                                y + 5f,
                                shadingPaint
                            )
                        }
                    }
                }
            }

            Mode.BROKEN -> {

                val spacing = 7

                for (y in 0 until height step spacing) {

                    for (x in 0 until width step spacing) {

                        val darkness = 255 - gray[y * width + x]

                        val threshold = (
                            175f - shading * 50f
                        ).toInt().coerceIn(45, 230)

                        if (darkness > threshold) {

                            shadingPaint.strokeWidth =
                                max(0.6f, thickness * 0.65f)

                            shadingPaint.style = Paint.Style.STROKE

                            canvas.drawLine(
                                x.toFloat(),
                                y.toFloat(),
                                x + 3f,
                                y - 2f,
                                shadingPaint
                            )
                        }
                    }
                }
            }
        }

        input.recycle()

        return output
    }
}
