
package com.gadlyworks.stencilstudio

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Canvas
import java.io.ByteArrayOutputStream

object EscPosPrinter {

    fun createRaster(source: Bitmap): ByteArray {

        // Common 58mm printer raster width.
        // This is a test setting, not confirmed TY01-B hardware data.
        val targetWidth = 384

        val ratio = targetWidth.toFloat() / source.width
        val targetHeight = (source.height * ratio).toInt()
            .coerceAtLeast(1)

        val bitmap = Bitmap.createScaledBitmap(
            source,
            targetWidth,
            targetHeight,
            true
        )

        val bytesPerRow = (targetWidth + 7) / 8

        val output = ByteArrayOutputStream()

        // Initialize printer.
        output.write(byteArrayOf(0x1B, 0x40))

        // GS v 0 raster bitmap command.
        output.write(
            byteArrayOf(
                0x1D, 0x76, 0x30, 0x00,
                (bytesPerRow and 0xFF).toByte(),
                ((bytesPerRow shr 8) and 0xFF).toByte(),
                (targetHeight and 0xFF).toByte(),
                ((targetHeight shr 8) and 0xFF).toByte()
            )
        )

        for (y in 0 until targetHeight) {

            for (byteIndex in 0 until bytesPerRow) {

                var value = 0

                for (bit in 0..7) {

                    val x = byteIndex * 8 + bit

                    if (x < targetWidth) {

                        val color = bitmap.getPixel(x, y)

                        val gray =
                            Color.red(color) * 0.299 +
                            Color.green(color) * 0.587 +
                            Color.blue(color) * 0.114

                        // Black pixel = 1.
                        if (gray < 170) {
                            value = value or (1 shl (7 - bit))
                        }
                    }
                }

                output.write(value)
            }
        }

        // Feed paper.
        output.write(byteArrayOf(0x0A, 0x0A, 0x0A))

        return output.toByteArray()
    }
}
