package com.gadlyworks.stencilstudio

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.graphics.drawable.GradientDrawable
import java.util.concurrent.Executors

class AIStudioActivity : Activity() {

    private lateinit var engine: MobileSamEngine
    private lateinit var selectionView: SelectionView
    private lateinit var outputView: ImageView
    private lateinit var statusText: TextView

    private val executor = Executors.newSingleThreadExecutor()

    private var source: Bitmap? = null
    private var extracted: Bitmap? = null

    companion object {
        private const val PICK_IMAGE = 501
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        engine = MobileSamEngine(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 16, 16, 16)
            setBackgroundColor(Color.rgb(15, 19, 25))
        }

        fun button(label: String, action: () -> Unit): Button {
            return Button(this).apply {
                text = label
                setOnClickListener { action() }
            }
        }

        val title = TextView(this).apply {
            text = "AI STUDIO"
            textSize = 23f
            setTextColor(Color.WHITE)
        }

        statusText = TextView(this).apply {
            text = "Loading MobileSAM..."
            textSize = 14f
            setTextColor(Color.rgb(0, 205, 174))
            setPadding(0, 8, 0, 8)
        }

        selectionView = SelectionView()
        outputView = ImageView(this).apply {
            setBackgroundColor(Color.WHITE)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }

        root.addView(title)
        root.addView(statusText)
        root.addView(
            button("OPEN TATTOO PHOTO") {
                openImage()
            }
        )

        root.addView(
            TextView(this).apply {
                text = "Draw a rectangle around the tattoo."
                setTextColor(Color.LTGRAY)
                setPadding(0, 8, 0, 8)
            }
        )

        root.addView(
            selectionView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        root.addView(
            button("EXTRACT TATTOO WITH AI") {
                extractTattoo()
            }
        )

        root.addView(
            TextView(this).apply {
                text = "EXTRACTED RESULT"
                setTextColor(Color.WHITE)
                setPadding(0, 12, 0, 6)
            }
        )

        root.addView(
            outputView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        root.addView(
            button("BACK") {
                finish()
            }
        )

        setContentView(root)

        executor.execute {
            val loaded = engine.load()

            runOnUiThread {
                statusText.text = engine.status
                statusText.setTextColor(
                    if (loaded) Color.rgb(0, 205, 174)
                    else Color.RED
                )
            }
        }
    }

    private fun openImage() {
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "image/*"
        }

        startActivityForResult(intent, PICK_IMAGE)
    }

    @Deprecated("Legacy image picker result")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (
            requestCode == PICK_IMAGE &&
            resultCode == RESULT_OK &&
            data?.data != null
        ) {
            try {
                val bitmap = contentResolver.openInputStream(
                    data.data!!
                )?.use {
                    BitmapFactory.decodeStream(it)
                }

                if (bitmap != null) {
                    source = bitmap
                    selectionView.setImage(bitmap)
                    outputView.setImageBitmap(null)
                    extracted = null
                } else {
                    Toast.makeText(
                        this,
                        "Could not open image",
                        Toast.LENGTH_SHORT
                    ).show()
                }

            } catch (e: Exception) {
                Toast.makeText(
                    this,
                    "Image error: ${e.message}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun extractTattoo() {
        val bitmap = source

        if (bitmap == null) {
            Toast.makeText(
                this,
                "Open a tattoo photo first",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        if (!engine.isReady) {
            Toast.makeText(
                this,
                "AI model is not ready",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val box = selectionView.getBitmapSelection()

        if (box == null) {
            Toast.makeText(
                this,
                "Draw a rectangle around the tattoo",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        statusText.text = "AI is extracting the tattoo..."

        executor.execute {
            try {
                val result = engine.extractWithBox(
                    bitmap,
                    box.left,
                    box.top,
                    box.right,
                    box.bottom
                )

                runOnUiThread {
                    extracted = result
                    outputView.setImageBitmap(result)
                    statusText.text = "Extraction finished"
                }

            } catch (e: Exception) {
                runOnUiThread {
                    statusText.text =
                        "Extraction failed: ${e.message}"
                }
            }
        }
    }

    override fun onDestroy() {
        executor.shutdown()
        engine.close()
        super.onDestroy()
    }

    private inner class SelectionView : View(this) {

        private val imagePaint = Paint(
            Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG
        )

        private val boxPaint = Paint(
            Paint.ANTI_ALIAS_FLAG
        ).apply {
            color = Color.rgb(0, 205, 174)
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }

        private var bitmap: Bitmap? = null
        private var startX = 0f
        private var startY = 0f
        private var endX = 0f
        private var endY = 0f
        private var selecting = false
        private var hasSelection = false

        private fun imageRect(): RectF {
            val image = bitmap ?: return RectF()

            val scale = minOf(
                width.toFloat() / image.width,
                height.toFloat() / image.height
            )

            val w = image.width * scale
            val h = image.height * scale

            val left = (width - w) / 2f
            val top = (height - h) / 2f

            return RectF(left, top, left + w, top + h)
        }

        fun setImage(image: Bitmap) {
            bitmap = image
            hasSelection = false
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)

            canvas.drawColor(Color.rgb(27, 34, 43))

            val image = bitmap ?: return
            val rect = imageRect()

            canvas.drawBitmap(image, null, rect, imagePaint)

            if (hasSelection || selecting) {
                canvas.drawRect(
                    minOf(startX, endX),
                    minOf(startY, endY),
                    maxOf(startX, endX),
                    maxOf(startY, endY),
                    boxPaint
                )
            }
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            val rect = imageRect()

            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    if (!rect.contains(event.x, event.y)) {
                        return false
                    }

                    startX = event.x.coerceIn(rect.left, rect.right)
                    startY = event.y.coerceIn(rect.top, rect.bottom)

                    endX = startX
                    endY = startY

                    selecting = true
                    hasSelection = false
                    invalidate()
                    return true
                }

                MotionEvent.ACTION_MOVE -> {
                    if (selecting) {
                        endX = event.x.coerceIn(rect.left, rect.right)
                        endY = event.y.coerceIn(rect.top, rect.bottom)
                        invalidate()
                    }
                    return true
                }

                MotionEvent.ACTION_UP -> {
                    if (selecting) {
                        endX = event.x.coerceIn(rect.left, rect.right)
                        endY = event.y.coerceIn(rect.top, rect.bottom)

                        selecting = false

                        hasSelection =
                            kotlin.math.abs(endX - startX) > 10f &&
                            kotlin.math.abs(endY - startY) > 10f

                        invalidate()
                    }
                    return true
                }
            }

            return true
        }

        fun getBitmapSelection(): RectF? {
            val image = bitmap ?: return null
            if (!hasSelection) return null

            val rect = imageRect()

            if (rect.width() <= 0f || rect.height() <= 0f) {
                return null
            }

            val scaleX = image.width / rect.width()
            val scaleY = image.height / rect.height()

            val left = minOf(startX, endX)
            val top = minOf(startY, endY)
            val right = maxOf(startX, endX)
            val bottom = maxOf(startY, endY)

            return RectF(
                ((left - rect.left) * scaleX).coerceIn(0f, image.width.toFloat()),
                ((top - rect.top) * scaleY).coerceIn(0f, image.height.toFloat()),
                ((right - rect.left) * scaleX).coerceIn(0f, image.width.toFloat()),
                ((bottom - rect.top) * scaleY).coerceIn(0f, image.height.toFloat())
            )
        }
    }
}
