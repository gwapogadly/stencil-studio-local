
package com.gadlyworks.stencilstudio

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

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

        // Limit processing size to reduce memory and CPU usage.
        val maxDimension = 1200
        val scale = min(
            1f,
            maxDimension.toFloat() /
                max(source.width, source.height)
        )

        val width = max(1, (source.width * scale).toInt())
        val height = max(1, (source.height * scale).toInt())

        val input = Bitmap.createScaledBitmap(
            source, width, height, true
        )

        val pixels = IntArray(width * height)
        input.getPixels(pixels, 0, width, 0, 0, width, height)

        // Convert image to grayscale.
        val rawGray = IntArray(pixels.size)

        for (i in pixels.indices) {
            val color = pixels[i]

            rawGray[i] = (
                Color.red(color) * 0.299f +
                Color.green(color) * 0.587f +
                Color.blue(color) * 0.114f
            ).toInt()
        }

        // Adjustable smoothing.
        val gray = rawGray.copyOf()
        val smooth = settings.smoothing.coerceIn(0f, 1f)

        if (smooth > 0f && width > 2 && height > 2) {
            for (y in 1 until height - 1) {
                for (x in 1 until width - 1) {
                    val index = y * width + x
                    var total = 0

                    for (dy in -1..1) {
                        for (dx in -1..1) {
                            total += rawGray[
                                (y + dy) * width + x + dx
                            ]
                        }
                    }

                    val average = total / 9

                    gray[index] = (
                        rawGray[index] * (1f - smooth) +
                        average * smooth
                    ).toInt()
                }
            }
        }

        // Contrast adjustment.
        val contrast = settings.contrast.coerceIn(0.5f, 2f)

        for (i in gray.indices) {
            gray[i] = (
                (gray[i] - 128f) * contrast + 128f
            ).toInt().coerceIn(0, 255)
        }

        val output = Bitmap.createBitmap(
            width,
            height,
            Bitmap.Config.ARGB_8888
        )

        val canvas = Canvas(output)
        canvas.drawColor(Color.WHITE)

        val thickness =
            settings.lineThickness.coerceIn(0.5f, 6f)

        val sharpness =
            settings.sharpness.coerceIn(0.5f, 2f)

        val shading =
            settings.shadingIntensity.coerceIn(0f, 2f)

        // Natural ink strokes.
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = settings.lineColor
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = thickness
        }

        // Fine lines are thinner.
        if (mode == Mode.FINE) {
            ink.strokeWidth = max(0.45f, thickness * 0.55f)
        }

        val edgeThreshold = 340f / sharpness

        // Draw slightly irregular hand-drawn edge strokes.
        // Each stroke follows the local edge direction.
        for (y in 2 until height - 2 step 2) {
            for (x in 2 until width - 2 step 2) {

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

                val strength = abs(gx) + abs(gy)

                if (strength > edgeThreshold) {

                    val random = noise(x, y)

                    // Tangent direction follows the detected contour.
                    val angle = kotlin.math.atan2(
                        gy.toDouble(),
                        gx.toDouble()
                    ) + Math.PI / 2.0

                    val length = (
                        2.0 + random * 2.0
                    )

                    val dx = cos(angle) * length
                    val dy = sin(angle) * length

                    // Small controlled irregularity.
                    val jitterX = (random - 0.5) * 0.8
                    val jitterY = (noise(y, x) - 0.5) * 0.8

                    val gapStroke =
                        mode == Mode.BROKEN &&
                        noise(x + 31, y + 17) < 0.22

                    if (!gapStroke) {
                        val localStrength = (
                            strength / 1800f
                        ).coerceIn(0f, 1f)

                        ink.strokeWidth = (
                            if (mode == Mode.FINE) {
                                thickness * 0.4f
                            } else {
                                thickness * (
                                    0.65f + localStrength * 0.45f
                                )
                            }
                        ).coerceAtLeast(0.4f)

                        canvas.drawLine(
                            (x + jitterX - dx / 2).toFloat(),
                            (y + jitterY - dy / 2).toFloat(),
                            (x + jitterX + dx / 2).toFloat(),
                            (y + jitterY + dy / 2).toFloat(),
                            ink
                        )
                    }
                }
            }
        }

        // Shading paint uses the same ink color.
        val shadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = settings.lineColor
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        // Shading density is based on the darkness of the source.
        when (mode) {

            Mode.LINE, Mode.FINE -> {
                // Outline only.
            }

            Mode.DOTS -> {
                val spacing = 6
                val threshold = (
                    195f - shading * 65f
                ).toInt().coerceIn(45, 240)

                shadePaint.style = Paint.Style.FILL

                for (y in 3 until height - 3 step spacing) {
                    for (x in 3 until width - 3 step spacing) {

                        val px = x + (noise(x, y) * 3f).toInt()
                        val py = y + (noise(y, x) * 3f).toInt()

                        val darkness = 255 - gray[
                            py.coerceIn(0, height - 1) * width +
                            px.coerceIn(0, width - 1)
                        ]

                        if (darkness > threshold) {
                            val radius = (
                                0.35f +
                                darkness / 255f * 1.7f * shading
                            ).coerceIn(0.35f, 2.8f)

                            canvas.drawCircle(
                                px.toFloat(),
                                py.toFloat(),
                                radius,
                                shadePaint
                            )
                        }
                    }
                }
            }

            Mode.HATCH -> {
                drawHatching(
                    canvas, gray, width, height,
                    shadePaint, shading, thickness
                )
            }

            Mode.BROKEN -> {
                drawBrokenShading(
                    canvas, gray, width, height,
                    shadePaint, shading, thickness
                )
            }
        }

        return output
    }

    // Broken ink strokes for tattoo shadow areas.
    private fun drawBrokenShading(
        canvas: Canvas,
        gray: IntArray,
        width: Int,
        height: Int,
        paint: Paint,
        shading: Float,
        thickness: Float
    ) {
        val spacing = 5
        val threshold = (
            205f - shading * 75f
        ).toInt().coerceIn(40, 240)

        for (y in 3 until height - 3 step spacing) {
            for (x in 3 until width - 3 step spacing) {

                val jitterX = (
                    (noise(x, y) - 0.5f) * 3f
                )

                val jitterY = (
                    (noise(y, x) - 0.5f) * 3f
                )

                val px = (x + jitterX).toInt()
                    .coerceIn(0, width - 1)

                val py = (y + jitterY).toInt()
                    .coerceIn(0, height - 1)

                val darkness = 255 - gray[py * width + px]

                if (darkness > threshold) {

                    // Darker source areas receive more strokes.
                    val density = (
                        (darkness - threshold).toFloat() /
                        (255f - threshold).coerceAtLeast(1f)
                    ).coerceIn(0f, 1f)

                    val random = noise(x + 71, y + 29)

                    if (random < density * shading.coerceAtMost(1.5f)) {

                        val angle = (
                            -0.65f +
                            noise(y + 19, x + 43) * 0.55f
                        )

                        val length = (
                            2f + density * 4f +
                            noise(x + 11, y + 37) * 2f
                        )

                        paint.strokeWidth = max(
                            0.5f,
                            thickness * (
                                0.35f + density * 0.45f
                            )
                        )

                        val dx = kotlin.math.cos(angle) * length
                        val dy = kotlin.math.sin(angle) * length

                        canvas.drawLine(
                            px - dx / 2f,
                            py - dy / 2f,
                            px + dx / 2f,
                            py + dy / 2f,
                            paint
                        )

                        // Very dark areas sometimes get a second,
                        // differently angled broken stroke.
                        if (
                            density > 0.72f &&
                            noise(x + 101, y + 53) > 0.55f
                        ) {
                            val secondLength = length * 0.7f

                            canvas.drawLine(
                                px - secondLength / 2f,
                                py + secondLength / 2f,
                                px + secondLength / 2f,
                                py - secondLength / 2f,
                                paint
                            )
                        }
                    }
                }
            }
        }
    }

    // Cross-hatching for darker areas.
    private fun drawHatching(
        canvas: Canvas,
        gray: IntArray,
        width: Int,
        height: Int,
        paint: Paint,
        shading: Float,
        thickness: Float
    ) {
        val spacing = 7
        val threshold = (
            190f - shading * 55f
        ).toInt().coerceIn(40, 240)

        paint.strokeWidth = max(0.5f, thickness * 0.55f)

        for (y in 2 until height - 2 step spacing) {
            for (x in 2 until width - 2 step spacing) {

                val darkness = 255 - gray[y * width + x]

                if (darkness > threshold) {
                    val length = 4f + darkness / 255f * 3f

                    canvas.drawLine(
                        x.toFloat(),
                        y.toFloat(),
                        x + length,
                        y - length,
                        paint
                    )
                }

                if (darkness > threshold + 45) {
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

    // Repeatable irregular values: natural variation without
    // random changes every time the same image is processed.
    private fun noise(x: Int, y: Int): Float {
        var value = x * 374761393 + y * 668265263
        value = (value xor (value shr 13)) * 1274126177
        value = value xor (value shr 16)

        return (value and 0x7fffffff) / 2147483647f
    }
}
