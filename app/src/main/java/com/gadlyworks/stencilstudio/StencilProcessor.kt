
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
        LINE, FINE, DOTS, HATCH, BROKEN
    }

    data class Settings(
        val lineThickness: Float = 1.5f,
        val contrast: Float = 1.0f,
        val sharpness: Float = 1.0f,
        val shadingIntensity: Float = 1.0f,
        val lineColor: Int = Color.BLACK,
        val smoothing: Float = 0f
    )

    fun process(
        source: Bitmap,
        mode: Mode,
        settings: Settings = Settings()
    ): Bitmap {

        val maxWidth = 1200
        val scale = min(1f, maxWidth.toFloat() / source.width)
        val width = max(1, (source.width * scale).toInt())
        val height = max(1, (source.height * scale).toInt())

        val input = Bitmap.createScaledBitmap(
            source, width, height, true
        )

        val pixels = IntArray(width * height)
        input.getPixels(pixels, 0, width, 0, 0, width, height)

        val rawGray = IntArray(pixels.size)

        for (i in pixels.indices) {
            val c = pixels[i]
            rawGray[i] = (
                Color.red(c) * 0.299f +
                Color.green(c) * 0.587f +
                Color.blue(c) * 0.114f
            ).toInt()
        }

        // Adjustable 3x3 smoothing.
        val smoothAmount = settings.smoothing.coerceIn(0f, 1f)
        val gray = rawGray.copyOf()

        if (smoothAmount > 0f && width > 2 && height > 2) {
            for (y in 1 until height - 1) {
                for (x in 1 until width - 1) {
                    val i = y * width + x
                    var total = 0

                    for (dy in -1..1) {
                        for (dx in -1..1) {
                            total += rawGray[
                                (y + dy) * width + x + dx
                            ]
                        }
                    }

                    val average = total / 9
                    gray[i] = (
                        rawGray[i] * (1f - smoothAmount) +
                        average * smoothAmount
                    ).toInt()
                }
            }
        }

        val contrast = settings.contrast.coerceIn(0.5f, 2f)

        for (i in gray.indices) {
            gray[i] = (
                (gray[i] - 128f) * contrast + 128f
            ).toInt().coerceIn(0, 255)
        }

        val output = Bitmap.createBitmap(
            width, height, Bitmap.Config.ARGB_8888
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
        val edgeThreshold = 340f / sharpness

        // Sobel edge detection.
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

                if (abs(gx) + abs(gy) > edgeThreshold) {
                    val radius = if (mode == Mode.FINE) {
                        max(0.35f, thickness * 0.35f)
                    } else {
                        thickness * 0.5f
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

        // Shading generation.
        when (mode) {
            Mode.LINE, Mode.FINE -> Unit

            Mode.DOTS -> {
                val spacing = 7
                val threshold = (185f - shading * 65f)
                    .toInt().coerceIn(45, 240)

                for (y in 2 until height - 2 step spacing) {
                    for (x in 2 until width - 2 step spacing) {
                        val darkness = 255 - gray[y * width + x]

                        if (darkness > threshold) {
                            val radius = (
                                0.45f +
                                darkness / 255f * 1.5f * shading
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
                val threshold = (175f - shading * 45f)
                    .toInt().coerceIn(45, 230)

                shadingPaint.style = Paint.Style.STROKE
                shadingPaint.strokeWidth = max(0.6f, thickness * 0.65f)

                for (y in 0 until height step spacing) {
                    for (x in 0 until width step spacing) {
                        val darkness = 255 - gray[y * width + x]

                        if (darkness > threshold) {
                            canvas.drawLine(
                                x.toFloat(), y.toFloat(),
                                x + 5f, y - 5f, shadingPaint
                            )
                        }

                        if (darkness > threshold + 45) {
                            canvas.drawLine(
                                x.toFloat(), y.toFloat(),
                                x + 5f, y + 5f, shadingPaint
                            )
                        }
                    }
                }
            }

            Mode.BROKEN -> {
                val spacing = 7
                val threshold = (175f - shading * 50f)
                    .toInt().coerceIn(45, 230)

                shadingPaint.style = Paint.Style.STROKE
                shadingPaint.strokeWidth = max(0.6f, thickness * 0.65f)

                for (y in 0 until height step spacing) {
                    for (x in 0 until width step spacing) {
                        val darkness = 255 - gray[y * width + x]

                        if (darkness > threshold) {
                            canvas.drawLine(
                                x.toFloat(), y.toFloat(),
                                x + 3f, y - 2f, shadingPaint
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
