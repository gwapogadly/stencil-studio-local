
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

    private lateinit var lineSlider: SeekBar
    private lateinit var contrastSlider: SeekBar
    private lateinit var detailSlider: SeekBar
    private lateinit var shadingSlider: SeekBar
    private lateinit var smoothingSlider: SeekBar

    private var original: Bitmap? = null
    private var workingSource: Bitmap? = null
    private var result: Bitmap? = null
    private var printer: BluetoothDevice? = null

    private var currentMode = StencilProcessor.Mode.LINE
    private var selectedColor = Color.BLACK
    private var processing = false
    private var screen = "HOME"
    private var processingVersion = 0

    private data class EditState(
        val source: Bitmap,
        val result: Bitmap,
        val mode: StencilProcessor.Mode,
        val line: Int,
        val contrast: Int,
        val detail: Int,
        val shading: Int,
        val smoothing: Int,
        val color: Int
    )

    private val history = mutableListOf<EditState>()
    private var historyIndex = -1
    private val maxHistory = 8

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
        showHomeScreen()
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

    // ----------------------------------------------------
    // HOME SCREEN
    // ----------------------------------------------------

    private fun showHomeScreen() {
        screen = "HOME"

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(28), dp(24), dp(28))
            setBackgroundColor(bg)
        }

        val brand = TextView(this).apply {
            text = "STENCIL\nSTUDIO"
            textSize = 34f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(white)
        }

        val subtitle = TextView(this).apply {
            text = "OFFLINE TATTOO STENCIL WORKSPACE"
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(accent)
        }

        root.addView(brand)
        root.addView(subtitle)
        addSpace(root, 42)

        addButton(root, "＋  CREATE NEW STENCIL", true) {
            openImagePicker()
        }

        addSpace(root, 10)

        addButton(root, "OPEN CURRENT PROJECT") {
            if (workingSource != null) {
                showEditorScreen()
            } else {
                message("Create a stencil first")
            }
       addButton(root, "AI STUDIO", true) {
            startActivity(
            Intent(this, AIStudioActivity::class.java)
        )
         }     
        }

        addSpace(root, 10)

        addButton(root, "SETTINGS") {
            AlertDialog.Builder(this)
                .setTitle("Stencil Studio")
                .setMessage(
                    "Offline tattoo stencil editor\n" +
                    "Hand-drawn outline and shading tools\n" +
                    "Bluetooth thermal printer support"
                )
                .setPositiveButton("OK", null)
                .show()
        }

        addSpace(root, 40)

        val footer = TextView(this).apply {
            text = "MADE FOR TATTOO ARTISTS"
            textSize = 10f
            gravity = Gravity.CENTER
            setTextColor(muted)
        }

        root.addView(footer)
        setContentView(root)
    }

    // ----------------------------------------------------
    // EDITOR SCREEN
    // ----------------------------------------------------

    private fun showEditorScreen() {
        if (workingSource == null) {
            message("Upload an image first")
            return
        }

        screen = "EDITOR"

        val scroll = ScrollView(this).apply {
            setFillViewport(true)
            setBackgroundColor(bg)
            isVerticalScrollBarEnabled = false
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(26))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val back = Button(this).apply {
            text = "‹ BACK"
            textSize = 12f
            isAllCaps = false
            setTextColor(white)
            background = rounded(panel, 10)
            setOnClickListener { showHomeScreen() }
        }

        val heading = TextView(this).apply {
            text = "PHOTO EDITOR"
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(white)
            gravity = Gravity.CENTER
        }

        header.addView(back)
        header.addView(
            heading,
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        root.addView(header)
        addSpace(root, 12)

        status = TextView(this).apply {
            text = "Ready to edit"
            textSize = 12f
            setTextColor(accent)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = rounded(panel, 12)
        }
        root.addView(status)

        addSpace(root, 12)

        // IMAGE PREVIEW

        val previewFrame = FrameLayout(this).apply {
            background = rounded(Color.WHITE, 14)
        }

        preview = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.WHITE)
        }

        emptyState = TextView(this).apply {
            text = "YOUR STENCIL PREVIEW"
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(Color.DKGRAY)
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
            LinearLayout.LayoutParams(-1, dp(310))
        )

        addSpace(root, 16)

        // HISTORY CONTROLS

        addSectionTitle(root, "EDIT HISTORY")

        val historyRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        addCompactButton(historyRow, "↶ UNDO") {
        undo()
        }

        addCompactButton(historyRow, "↷ REDO") {
        redo()
        }

        root.addView(historyRow)

        addSpace(root, 16)

        // EFFECTS

        addSectionTitle(root, "STENCIL EFFECTS")
        addDescription(root, "Choose a style for your tattoo stencil.")

        addButton(root, "CLEAN LINE") {
            selectEffect(StencilProcessor.Mode.LINE)
        }

        addButton(root, "FINE LINE") {
            selectEffect(StencilProcessor.Mode.FINE)
        }

        addButton(root, "DOTTED SHADING") {
            selectEffect(StencilProcessor.Mode.DOTS)
        }

        addButton(root, "CROSS HATCHING") {
            selectEffect(StencilProcessor.Mode.HATCH)
        }

        addButton(root, "HAND-DRAWN BROKEN SHADING", true) {
            selectEffect(StencilProcessor.Mode.BROKEN)
        }

        addSpace(root, 16)

        // SLIDERS

        addSectionTitle(root, "STENCIL ADJUSTMENTS")
        addDescription(
            root,
            "Move a slider and release it to update the preview."
        )

        lineSlider = addSlider(root, "Line thickness", 25)
        contrastSlider = addSlider(root, "Contrast", 50)
        detailSlider = addSlider(root, "Detail strength", 50)
        shadingSlider = addSlider(root, "Shading intensity", 50)
        smoothingSlider = addSlider(root, "Line smoothing", 0)

        addSpace(root, 14)

        // COLOR

        addSectionTitle(root, "STENCIL COLOR")

        val colors = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        addColorButton(colors, "BLACK", Color.BLACK)
        addColorButton(colors, "BLUE", Color.rgb(35, 85, 210))
        addColorButton(colors, "PURPLE", Color.rgb(125, 55, 190))

        root.addView(colors)

        addSpace(root, 14)

        addButton(root, "APPLY ADJUSTMENTS", true) {
            applySettings()
        }

        addButton(root, "RESET ADJUSTMENTS") {
            resetAdjustments()
        }

        addSpace(root, 14)

        // IMAGE TOOLS

        addSectionTitle(root, "IMAGE TOOLS")

        addButton(root, "MIRROR DESIGN") {
            transformImage(true)
        }

        addButton(root, "ROTATE 90°") {
            transformImage(false)
        }

        addButton(root, "RESET ORIGINAL IMAGE") {
            resetOriginal()
        }

        addSpace(root, 14)

        // SAVE AND PRINT

        addSectionTitle(root, "SAVE AND PRINT")

        addButton(root, "SAVE STENCIL TO GALLERY", true) {
            saveImage()
        }

        addButton(root, "CONNECT BLUETOOTH PRINTER") {
            selectPrinter()
        }

        addButton(root, "PRINT STENCIL", true) {
            printImage()
        }

        addSpace(root, 20)

        val footer = TextView(this).apply {
            text = "STENCIL STUDIO"
            textSize = 10f
            gravity = Gravity.CENTER
            setTextColor(muted)
        }

        root.addView(footer)

        scroll.addView(root)
        setContentView(scroll)

        showImage()
    }

    // ----------------------------------------------------
    // UI HELPERS
    // ----------------------------------------------------

    private fun addSpace(parent: LinearLayout, height: Int) {
        parent.addView(
            View(this),
            LinearLayout.LayoutParams(1, dp(height))
        )
    }

    private fun addSectionTitle(
        parent: LinearLayout,
        text: String
    ) {
        val title = TextView(this).apply {
            this.text = text
            textSize = 15f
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
        addSpace(parent, 9)
    }

    private fun addButton(
        parent: LinearLayout,
        label: String,
        primary: Boolean = false,
        action: () -> Unit
    ) {
        val button = Button(this).apply {
            text = label
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            isAllCaps = false
            setTextColor(if (primary) Color.BLACK else white)
            background = rounded(
                if (primary) accent else panel,
                12
            )
            setOnClickListener { action() }
        }

        parent.addView(
            button,
            LinearLayout.LayoutParams(-1, dp(52)).apply {
                bottomMargin = dp(8)
            }
        )
    }

    private fun addCompactButton(
    parent: LinearLayout,
    label: String,
    action: () -> Unit
    ) {
        val button = Button(this).apply {
            text = label
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            isAllCaps = false
            setTextColor(white)
            background = rounded(panel, 10)
            setOnClickListener { action() }
        }

        parent.addView(
            button,
            LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                marginEnd = dp(5)
            }
        )
    }

    private fun addSlider(
        parent: LinearLayout,
        label: String,
        initial: Int
    ): SeekBar {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(7), dp(12), dp(7))
            background = rounded(panel, 12)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val title = TextView(this).apply {
            text = label
            textSize = 13f
            setTextColor(white)
        }

        val value = TextView(this).apply {
            text = "$initial%"
            textSize = 12f
            gravity = Gravity.END
            setTextColor(accent)
        }

        header.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(value)

        val slider = SeekBar(this).apply {
            max = 100
            progress = initial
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
                        value.text = "$progress%"
                    }

                    override fun onStartTrackingTouch(
                        seekBar: SeekBar?
                    ) {}

                    override fun onStopTrackingTouch(
                        seekBar: SeekBar?
                    ) {
                        applySettings()
                    }
                }
            )
        }

        container.addView(header)
        container.addView(slider)

        parent.addView(
            container,
            LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(7)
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
                applySettings()
                message("$label selected")
            }
        }

        parent.addView(
            button,
            LinearLayout.LayoutParams(0, dp(46), 1f).apply {
                marginEnd = dp(5)
            }
        )
    }

    // ----------------------------------------------------
    // EFFECTS AND PROCESSING
    // ----------------------------------------------------

    private fun selectEffect(mode: StencilProcessor.Mode) {
        currentMode = mode
        applySettings()
    }

    private fun getSettings(): StencilProcessor.Settings {
        return StencilProcessor.Settings(
            lineThickness = 0.5f + lineSlider.progress / 100f * 5.5f,
            contrast = 0.5f + contrastSlider.progress / 100f * 1.5f,
            sharpness = 0.5f + detailSlider.progress / 100f * 1.5f,
            shadingIntensity = shadingSlider.progress / 100f * 2f,
            lineColor = selectedColor,
            smoothing = smoothingSlider.progress / 100f
        )
    }

    private fun applySettings() {
        val source = workingSource ?: run {
            message("Upload an image first")
            return
        }

        if (processing) {
            processingVersion++
        }

        processing = true
        val version = ++processingVersion
        val sourceCopy = source.copy(Bitmap.Config.ARGB_8888, false)
        val settings = getSettings()
        val mode = currentMode

        status.text = "Drawing stencil..."

        executor.execute {
            try {
                val processed = StencilProcessor.process(
                    sourceCopy,
                    mode,
                    settings
                )

                runOnUiThread {
                    if (version == processingVersion) {
                        result = processed
                        processing = false
                        commitHistory()
                        showImage()
                        status.text = "Stencil updated"
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    if (version == processingVersion) {
                        processing = false
                        message("Processing failed: ${e.message}")
                    }
                }
            } finally {
                sourceCopy.recycle()
            }
        }
    }

    private fun resetAdjustments() {
        if (screen != "EDITOR") return

        lineSlider.progress = 25
        contrastSlider.progress = 50
        detailSlider.progress = 50
        shadingSlider.progress = 50
        smoothingSlider.progress = 0

        selectedColor = Color.BLACK
        currentMode = StencilProcessor.Mode.LINE
        applySettings()
    }

    // ----------------------------------------------------
    // UNDO / REDO
    // ----------------------------------------------------

    private fun captureState(): EditState? {
        val source = workingSource ?: return null
        val image = result ?: return null

        return EditState(
            source = source.copy(Bitmap.Config.ARGB_8888, false),
            result = image.copy(Bitmap.Config.ARGB_8888, false),
            mode = currentMode,
            line = lineSlider.progress,
            contrast = contrastSlider.progress,
            detail = detailSlider.progress,
            shading = shadingSlider.progress,
            smoothing = smoothingSlider.progress,
            color = selectedColor
        )
    }

    private fun commitHistory() {
        val state = captureState() ?: return

        while (history.size > historyIndex + 1) {
            history.removeAt(history.lastIndex)
        }

        history.add(state)
        historyIndex = history.lastIndex

        while (history.size > maxHistory) {
            history.removeAt(0)
            historyIndex--
        }
    }

    private fun restoreState(state: EditState) {
        processingVersion++
        processing = false

        workingSource = state.source.copy(Bitmap.Config.ARGB_8888, false)
        result = state.result.copy(Bitmap.Config.ARGB_8888, false)
        currentMode = state.mode
        selectedColor = state.color

        lineSlider.progress = state.line
        contrastSlider.progress = state.contrast
        detailSlider.progress = state.detail
        shadingSlider.progress = state.shading
        smoothingSlider.progress = state.smoothing

        showImage()
        status.text = "History restored"
    }

    private fun undo() {
        if (historyIndex <= 0) {
            message("Nothing to undo")
            return
        }

        historyIndex--
        restoreState(history[historyIndex])
        message("Undo")
    }

    private fun redo() {
        if (historyIndex >= history.lastIndex) {
            message("Nothing to redo")
            return
        }

        historyIndex++
        restoreState(history[historyIndex])
        message("Redo")
    }

    // ----------------------------------------------------
    // IMAGE LOADING AND TOOLS
    // ----------------------------------------------------

    private fun openImagePicker() {
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "image/*"
        }

        try {
            startActivityForResult(intent, PICK_IMAGE)
        } catch (e: Exception) {
            message("Unable to open gallery")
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
                        workingSource = bitmap
                        result = bitmap
                        currentMode = StencilProcessor.Mode.LINE
                        selectedColor = Color.BLACK

                        history.clear()
                        historyIndex = -1

                        showEditorScreen()
                        commitHistory()
                        message("Image loaded")
                    }
                } catch (e: Exception) {
                    message("Unable to load image: ${e.message}")
                }
            }
        }
    }

    private fun transformImage(mirror: Boolean) {
        val source = workingSource ?: return

        val matrix = Matrix().apply {
            if (mirror) {
                setScale(-1f, 1f)
            } else {
                postRotate(90f)
            }
        }

        workingSource = Bitmap.createBitmap(
            source, 0, 0, source.width, source.height, matrix, true
        )

        applySettings()
    }

    private fun resetOriginal() {
        val source = original ?: return

        workingSource = source
        currentMode = StencilProcessor.Mode.LINE
        selectedColor = Color.BLACK

        lineSlider.progress = 25
        contrastSlider.progress = 50
        detailSlider.progress = 50
        shadingSlider.progress = 50
        smoothingSlider.progress = 0

        applySettings()
    }

    private fun showImage() {
        val image = result
        preview.setImageBitmap(image)
        emptyState.visibility =
            if (image == null) View.VISIBLE else View.GONE
    }

    private fun message(text: String) {
        runOnUiThread {
            if (screen == "EDITOR" && ::status.isInitialized) {
                status.text = text
            }

            Toast.makeText(
                this,
                text,
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    // ----------------------------------------------------
    // SAVE IMAGE
    // ----------------------------------------------------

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
            ) ?: throw Exception("Unable to create gallery file")

            contentResolver.openOutputStream(uri)?.use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }

            message("Stencil saved to gallery")
        } catch (e: Exception) {
            message("Save failed: ${e.message}")
        }
    }

    // ----------------------------------------------------
    // BLUETOOTH PRINTER
    // ----------------------------------------------------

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
                socket = device.createRfcommSocketToServiceRecord(sppUUID)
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
        processingVersion++
        executor.shutdown()
        super.onDestroy()
    }
}
