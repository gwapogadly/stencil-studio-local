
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
        LINE, DOTS, HATCH
    }

    fun process(
        source: Bitmap,
        mode: Mode
    ): Bitmap {

        val maxWidth = 900
        val scale = min(
            1f,
            maxWidth.toFloat() / source.width
        )

        val width = max(1, (source.width * scale).toInt())
        val height = max(1, (source.height * scale).toInt())

        val input = Bitmap.createScaledBitmap(
            source, width, height, true
        )

        val pixels = IntArray(width * height)
        input.getPixels(
            pixels, 0, width, 0, 0, width, height
        )

        val gray = IntArray(pixels.size) { i ->
            val c = pixels[i]
            (
                Color.red(c) * 0.299f +
                Color.green(c) * 0.587f +
                Color.blue(c) * 0.114f
            ).toInt()
        }

        val output = Bitmap.createBitmap(
            width, height, Bitmap.Config.ARGB_8888
        )

        val canvas = Canvas(output)
        canvas.drawColor(Color.WHITE)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 1.4f
        }

        // Clean edge extraction using Sobel gradients.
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

                if (edge > 340) {
                    output.setPixel(x, y, Color.BLACK)
                }
            }
        }

        when (mode) {

            Mode.LINE -> {
                // Preserve the extracted outlines.
            }

            Mode.DOTS -> {
                val spacing = 6

                for (y in 2 until height - 2 step spacing) {
                    for (x in 2 until width - 2 step spacing) {

                        val darkness =
                            255 - gray[y * width + x]

                        if (darkness > 55) {
                            val radius = when {
                                darkness > 190 -> 1.8f
                                darkness > 125 -> 1.3f
                                else -> 0.8f
                            }

                            paint.style = Paint.Style.FILL
                            canvas.drawCircle(
                                x.toFloat(),
                                y.toFloat(),
                                radius,
                                paint
                            )
                        }
                    }
                }
            }

            Mode.HATCH -> {

                val spacing = 7

                // First diagonal direction.
                for (y in 0 until height step spacing) {
                    for (x in 0 until width step spacing) {

                        val darkness =
                            255 - gray[y * width + x]

                        if (darkness > 95) {
                            paint.strokeWidth = 0.9f
                            canvas.drawLine(
                                x.toFloat(),
                                y.toFloat(),
                                x + 4f,
                                y - 4f,
                                paint
                            )
                        }

                        if (darkness > 165) {
                            canvas.drawLine(
                                x.toFloat(),
                                y.toFloat(),
                                x + 4f,
                                y + 4f,
                                paint
                            )
                        }
                    }
                }
            }
        }

        return output
    }
}
