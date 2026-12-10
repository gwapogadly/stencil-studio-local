
package com.gadlyworks.stencilstudio

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.widget.*
import java.util.UUID
import java.util.concurrent.Executors

class MainActivity : Activity() {

    private lateinit var preview: ImageView
    private lateinit var emptyState: TextView
    private lateinit var status: TextView

    private lateinit var lineValue: TextView
    private lateinit var contrastValue: TextView
    private lateinit var detailValue: TextView
    private lateinit var shadingValue: TextView
    private lateinit var smoothingValue: TextView

    private lateinit var lineSlider: SeekBar
    private lateinit var contrastSlider: SeekBar
    private lateinit var detailSlider: SeekBar
    private lateinit var shadingSlider: SeekBar
    private lateinit var smoothingSlider: SeekBar

    private var original: Bitmap? = null
    private var result: Bitmap? = null
    private var printer: BluetoothDevice? = null

    private var currentMode = StencilProcessor.Mode.LINE
    private var selectedColor = Color.BLACK

    private val executor = Executors.newSingleThreadExecutor()

    private val sppUUID =
        UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    private val PICK_IMAGE = 1
    private val BLUETOOTH_PERMISSION = 100

    private val bg = Color.rgb(15, 19, 25)
    private val panel = Color.rgb(27, 34, 43)
    private val accent = Color.rgb(0, 205, 174)
    private val white = Color.WHITE
    private val muted = Color.rgb(166, 179, 192)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildInterface()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun rounded(
        color: Int,
        radius: Int = 16
    ): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }
    }

    private fun buildInterface() {
        val scroll = ScrollView(this).apply {
            setFillViewport(true)
            setBackgroundColor(bg)
            isVerticalScrollBarEnabled = false
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(20), dp(18), dp(28))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val brand = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val heading = TextView(this).apply {
            text = "STENCIL STUDIO"
            textSize = 23f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(white)
        }

        val subtitle = TextView(this).apply {
            text = "YOUR TATTOO DESIGN WORKSPACE"
            textSize = 10f
            setTextColor(muted)
        }

        brand.addView(heading)
        brand.addView(subtitle)

        val version = TextView(this).apply {
            text = "V1.3"
            textSize = 11f
            setTextColor(accent)
            setPadding(dp(10), dp(7), dp(10), dp(7))
            background = rounded(panel, 10)
        }

        header.addView(
            brand,
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        header.addView(version)
        root.addView(header)

        addSpace(root, 22)

        status = TextView(this).apply {
            text = "Ready to create your stencil"
            textSize = 12f
            setTextColor(accent)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = rounded(panel, 12)
        }
        root.addView(status)

        addSpace(root, 18)

        addButton(root, "＋  UPLOAD IMAGE", true) {
            openImagePicker()
        }

        addSpace(root, 16)
        addSectionTitle(root, "DESIGN PREVIEW")

        val previewFrame = FrameLayout(this).apply {
            background = rounded(Color.WHITE, 16)
        }

        preview = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.WHITE)
        }

        emptyState = TextView(this).apply {
            text = "YOUR DESIGN WILL APPEAR HERE\n\nUpload a tattoo image to get started."
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(Color.DKGRAY)
            setPadding(dp(20), dp(20), dp(20), dp(20))
        }

        previewFrame.addView(
            preview,
            FrameLayout.LayoutParams(-1, -1)
        )
        previewFrame.addView(
            emptyState,
            FrameLayout.LayoutParams(-1, -1)
        )

        root.addView(
            previewFrame,
            LinearLayout.LayoutParams(-1, dp(290))
        )

        addSpace(root, 22)

        addSectionTitle(root, "STENCIL EFFECTS")
        addDescription(root, "Choose a stencil style.")

        addButton(root, "CLEAN LINE STENCIL") {
            currentMode = StencilProcessor.Mode.LINE
            applySettings()
        }

        addButton(root, "FINE LINE STENCIL") {
            currentMode = StencilProcessor.Mode.FINE
            applySettings()
        }

        addButton(root, "DOTTED SHADING") {
            currentMode = StencilProcessor.Mode.DOTS
            applySettings()
        }

        addButton(root, "CROSS HATCHING") {
            currentMode = StencilProcessor.Mode.HATCH
            applySettings()
        }

        addButton(root, "BROKEN LINE SHADING") {
            currentMode = StencilProcessor.Mode.BROKEN
            applySettings()
        }

        addSpace(root, 18)

        // ADJUSTMENT SLIDERS
        addSectionTitle(root, "STENCIL ADJUSTMENTS")
        addDescription(
            root,
            "Change the appearance of your stencil."
        )

        lineSlider = addSlider(
            root, "Line thickness", 0, 100, 25
        ) { lineValue = it }

        contrastSlider = addSlider(
            root, "Contrast", 0, 100, 50
        ) { contrastValue = it }

        detailSlider = addSlider(
            root, "Detail / edge strength", 0, 100, 50
        ) { detailValue = it }

        shadingSlider = addSlider(
            root, "Shading intensity", 0, 100, 50
        ) { shadingValue = it }

        smoothingSlider = addSlider(
            root, "Line smoothing", 0, 100, 0
        ) { smoothingValue = it }

        addSpace(root, 12)

        // COLOR SELECTOR
        addSectionTitle(root, "STENCIL COLOR")
        addDescription(root, "Choose your stencil preview color.")

        val colors = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        addColorButton(colors, "BLACK", Color.BLACK)
        addColorButton(colors, "BLUE", Color.rgb(35, 85, 210))
        addColorButton(colors, "PURPLE", Color.rgb(125, 55, 190))

        root.addView(colors)

        addSpace(root, 12)

        addButton(root, "APPLY ADJUSTMENTS", true) {
            applySettings()
        }

        addButton(root, "RESET ADJUSTMENTS") {
            resetAdjustments()
        }

        addSpace(root, 18)

        // IMAGE TOOLS
        addSectionTitle(root, "IMAGE TOOLS")

        addButton(root, "MIRROR DESIGN") {
            mirror()
        }

        addButton(root, "ROTATE 90°") {
            rotateImage()
        }

        addButton(root, "RESET ORIGINAL IMAGE") {
            result = original
            currentMode = StencilProcessor.Mode.LINE
            showImage()
            message("Original image restored")
        }

        addSpace(root, 18)

        // SAVE
        addSectionTitle(root, "SAVE YOUR DESIGN")

        addButton(root, "SAVE STENCIL TO GALLERY", true) {
            saveImage()
        }

        addSpace(root, 18)

        // PRINTER
        addSectionTitle(root, "THERMAL PRINTER")
        addDescription(
            root,
            "Connect your paired Bluetooth tattoo printer."
        )

        addButton(root, "CONNECT BLUETOOTH PRINTER") {
            selectPrinter()
        }

        addButton(root, "PRINT STENCIL", true) {
            printImage()
        }

        addSpace(root, 24)

        val footer = TextView(this).apply {
            text = "STENCIL STUDIO • MADE FOR TATTOO ARTISTS"
            textSize = 10f
            gravity = Gravity.CENTER
            setTextColor(muted)
            setPadding(0, dp(12), 0, dp(12))
        }

        root.addView(footer)

        scroll.addView(root)
        setContentView(scroll)
    }

    private fun addSlider(
        parent: LinearLayout,
        label: String,
        minValue: Int,
        maxValue: Int,
        initial: Int,
        valueHolder: (TextView) -> Unit
    ): SeekBar {

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val title = TextView(this).apply {
            text = label
            textSize = 13f
            setTextColor(white)
        }

        val value = TextView(this).apply {
            text = "$initial%"
            textSize = 12f
            setTextColor(accent)
            gravity = Gravity.END
        }

        header.addView(
            title,
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        header.addView(value)

        val slider = SeekBar(this).apply {
            max = maxValue - minValue
            progress = initial - minValue
            progressTintList =
                android.content.res.ColorStateList.valueOf(accent)
            thumbTintList =
                android.content.res.ColorStateList.valueOf(accent)

            setOnSeekBarChangeListener(
                object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(
                        seekBar: SeekBar?,
                        progress: Int,
                        fromUser: Boolean
                    ) {
                        value.text = "${progress + minValue}%"
                    }

                    override fun onStartTrackingTouch(
                        seekBar: SeekBar?
                    ) {}

                    override fun onStopTrackingTouch(
                        seekBar: SeekBar?
                    ) {}
                }
            )
        }

        valueHolder(value)

        container.addView(header)
        container.addView(slider)

        container.setPadding(
            dp(12), dp(8), dp(12), dp(8)
        )
        container.background = rounded(panel, 12)

        parent.addView(
            container,
            LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(8)
            }
        )

        return slider
    }

    private fun addColorButton(
        parent: LinearLayout,
        label: String,
        color: Int
    ) {
        val button = Button(this).apply {
            text = label
            textSize = 10f
            isAllCaps = false
            setTextColor(white)
            background = rounded(color, 10)

            setOnClickListener {
                selectedColor = color
                message("$label stencil color selected")
            }
        }

        parent.addView(
            button,
            LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                marginEnd = dp(5)
            }
        )
    }

    private fun getSettings(): StencilProcessor.Settings {
        return StencilProcessor.Settings(
            lineThickness =
                0.5f + lineSlider.progress / 100f * 5.5f,

            contrast =
                0.5f + contrastSlider.progress / 100f * 1.5f,

            sharpness =
                0.5f + detailSlider.progress / 100f * 1.5f,

            shadingIntensity =
                shadingSlider.progress / 100f * 2f,

            lineColor = selectedColor,

            smoothing =
                smoothingSlider.progress / 100f
        )
    }

    private fun applySettings() {
        val source = original ?: run {
            message("Upload an image first")
            return
        }

        val settings = getSettings()
        val mode = currentMode

        status.text = "Processing stencil..."

        executor.execute {
            try {
                val processed = StencilProcessor.process(
                    source,
                    mode,
                    settings
                )

                runOnUiThread {
                    result = processed
                    showImage()
                    message("Stencil adjustments applied")
                }
            } catch (e: Exception) {
                message("Processing failed: ${e.message}")
            }
        }
    }

    private fun resetAdjustments() {
        lineSlider.progress = 25
        contrastSlider.progress = 50
        detailSlider.progress = 50
        shadingSlider.progress = 50
        smoothingSlider.progress = 0

        selectedColor = Color.BLACK
        currentMode = StencilProcessor.Mode.LINE

        applySettings()
    }

    private fun addSpace(
        parent: LinearLayout,
        height: Int
    ) {
        val space = View(this)
        parent.addView(
            space,
            LinearLayout.LayoutParams(1, dp(height))
        )
    }

    private fun addSectionTitle(
        parent: LinearLayout,
        text: String
    ) {
        val title = TextView(this).apply {
            this.text = text
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(white)
        }

        parent.addView(title)
        addSpace(parent, 5)
    }

    private fun addDescription(
        parent: LinearLayout,
        text: String
    ) {
        val description = TextView(this).apply {
            this.text = text
            textSize = 12f
            setTextColor(muted)
        }

        parent.addView(description)
        addSpace(parent, 10)
    }

    private fun addButton(
        parent: LinearLayout,
        label: String,
        primary: Boolean = false,
        action: () -> Unit
    ) {
        val button = Button(this).apply {
            text = label
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            isAllCaps = false
            setTextColor(if (primary) Color.BLACK else white)

            background = rounded(
                if (primary) accent else panel,
                12
            )

            setPadding(dp(12), 0, dp(12), 0)
            setOnClickListener { action() }
        }

        parent.addView(
            button,
            LinearLayout.LayoutParams(-1, dp(54)).apply {
                bottomMargin = dp(9)
            }
        )
    }

    private fun openImagePicker() {
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "image/*"
        }

        try {
            startActivityForResult(intent, PICK_IMAGE)
        } catch (e: Exception) {
            message("Unable to open image gallery")
        }
    }

    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode == PICK_IMAGE && resultCode == RESULT_OK) {
            val uri = data?.data ?: return

            executor.execute {
                try {
                    val bitmap = contentResolver
                        .openInputStream(uri)?.use {
                            BitmapFactory.decodeStream(it)
                        } ?: throw Exception("Image could not be decoded")

                    runOnUiThread {
                        original = bitmap
                        result = bitmap
                        showImage()
                        message("Image loaded successfully")
                    }
                } catch (e: Exception) {
                    message("Unable to load image: ${e.message}")
                }
            }
        }
    }

    private fun mirror() {
        val source = result ?: run {
            message("Upload an image first")
            return
        }

        val matrix = Matrix().apply {
            setScale(-1f, 1f)
        }

        result = Bitmap.createBitmap(
            source, 0, 0,
            source.width, source.height,
            matrix, true
        )

        showImage()
        message("Design mirrored")
    }

    private fun rotateImage() {
        val source = result ?: run {
            message("Upload an image first")
            return
        }

        val matrix = Matrix().apply {
            postRotate(90f)
        }

        result = Bitmap.createBitmap(
            source, 0, 0,
            source.width, source.height,
            matrix, true
        )

        showImage()
        message("Image rotated")
    }

    private fun showImage() {
        runOnUiThread {
            preview.setImageBitmap(result)
            emptyState.visibility =
                if (result == null) View.VISIBLE else View.GONE
        }
    }

    private fun message(text: String) {
        runOnUiThread {
            status.text = text
            Toast.makeText(
                this,
                text,
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun saveImage() {
        val bitmap = result ?: run {
            message("Nothing to save")
            return
        }

        try {
            val values = ContentValues().apply {
                put(
                    MediaStore.Images.Media.DISPLAY_NAME,
                    "Stencil_${System.currentTimeMillis()}.png"
                )
                put(
                    MediaStore.Images.Media.MIME_TYPE,
                    "image/png"
                )

                if (Build.VERSION.SDK_INT >= 29) {
                    put(
                        MediaStore.Images.Media.RELATIVE_PATH,
                        "Pictures/StencilStudio"
                    )
                }
            }

            val uri = contentResolver.insert(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                values
            )

            if (uri == null) {
                message("Unable to save image")
                return
            }

            contentResolver.openOutputStream(uri)?.use {
                bitmap.compress(
                    Bitmap.CompressFormat.PNG,
                    100,
                    it
                )
            }

            message("Stencil saved to gallery")

        } catch (e: Exception) {
            message("Save failed: ${e.message}")
        }
    }

    private fun bluetoothPermissionGranted(): Boolean {
        return Build.VERSION.SDK_INT < 31 ||
            checkSelfPermission(
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestBluetoothPermission() {
        if (Build.VERSION.SDK_INT >= 31) {
            requestPermissions(
                arrayOf(Manifest.permission.BLUETOOTH_CONNECT),
                BLUETOOTH_PERMISSION
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun selectPrinter() {
        if (!bluetoothPermissionGranted()) {
            requestBluetoothPermission()
            message("Allow Nearby Devices, then connect again")
            return
        }

        val adapter = BluetoothAdapter.getDefaultAdapter()

        if (adapter == null) {
            message("Bluetooth is not supported")
            return
        }

        if (!adapter.isEnabled) {
            message("Turn on Bluetooth first")
            return
        }

        try {
            val devices = adapter.bondedDevices.toList()

            if (devices.isEmpty()) {
                message("Pair your printer in Android Bluetooth settings")
                return
            }

            val names = devices.map {
                "${it.name ?: "Unknown"} - ${it.address}"
            }.toTypedArray()

            AlertDialog.Builder(this)
                .setTitle("Select your printer")
                .setItems(names) { _, index ->
                    printer = devices[index]
                    message("Selected: ${devices[index].name}")
                }
                .setNegativeButton("Cancel", null)
                .show()

        } catch (e: SecurityException) {
            message("Bluetooth permission required")
        }
    }

    private fun printImage() {
        val bitmap = result ?: run {
            message("Create a stencil first")
            return
        }

        val device = printer ?: run {
            message("Connect to your printer first")
            return
        }

        if (!bluetoothPermissionGranted()) {
            requestBluetoothPermission()
            return
        }

        status.text = "Connecting to printer..."

        executor.execute {
            var socket: BluetoothSocket? = null

            try {
                socket = device.createRfcommSocketToServiceRecord(
                    sppUUID
                )

                socket.connect()

                val data = EscPosPrinter.createRaster(bitmap)

                socket.outputStream.use { output ->
                    output.write(data)
                    output.flush()
                }

                runOnUiThread {
                    message("Print data sent successfully")
                }

            } catch (e: Exception) {
                runOnUiThread {
                    message("Print failed: ${e.message}")
                }

            } finally {
                try {
                    socket?.close()
                } catch (_: Exception) {
                }
            }
        }
    }

    override fun onDestroy() {
        executor.shutdown()
        super.onDestroy()
    }
}
