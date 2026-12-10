
package com.gadlyworks.stencilstudio

import android.content.Intent
import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.widget.*
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.Executors

class MainActivity : Activity() {

    private lateinit var preview: ImageView
    private lateinit var status: TextView

    private var original: Bitmap? = null
    private var result: Bitmap? = null
    private var printer: BluetoothDevice? = null

    private val executor = Executors.newSingleThreadExecutor()

    private val sppUUID: UUID =
        UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    private val PICK_IMAGE = 1

override fun onActivityResult(
    requestCode: Int,
    resultCode: Int,
    data: Intent?
) {
    super.onActivityResult(requestCode, resultCode, data)

    if (requestCode == PICK_IMAGE && resultCode == RESULT_OK) {
        val uri = data?.data ?: return

        try {
            contentResolver.openInputStream(uri)?.use {
                original = BitmapFactory.decodeStream(it)
            }

            result = original
            showImage()
            message("Photo loaded")

        } catch (e: Exception) {
            message("Unable to load photo")
        }
    }
}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildInterface()
    }

    private fun buildInterface() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 24, 20, 20)
            setBackgroundColor(Color.rgb(18, 18, 20))
        }

        val heading = TextView(this).apply {
            text = "STENCIL STUDIO"
            textSize = 25f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }

        status = TextView(this).apply {
            text = "Ready to create your stencil"
            textSize = 13f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
            setPadding(8, 12, 8, 12)
        }

        preview = ImageView(this).apply {
            setBackgroundColor(Color.WHITE)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }

        root.addView(heading)
        root.addView(status)
        root.addView(preview,
            LinearLayout.LayoutParams(
                -1, 0, 1f
            ).apply {
                setMargins(0, 12, 0, 16)
            }
        )

        addButton(root, "UPLOAD PHOTO") {
    val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
        type = "image/*"
    }
    startActivityForResult(intent, PICK_IMAGE)
        }

        addButton(root, "CLEAN LINE STENCIL") {
            process(StencilProcessor.Mode.LINE)
        }

        addButton(root, "DOTTED SHADING") {
            process(StencilProcessor.Mode.DOTS)
        }

        addButton(root, "CROSS HATCHING") {
            process(StencilProcessor.Mode.HATCH)
        }

        addButton(root, "MIRROR FOR TRANSFER") {
            mirror()
        }

        addButton(root, "SAVE TO GALLERY") {
            saveImage()
        }

        addButton(root, "CONNECT BLUETOOTH PRINTER") {
            selectPrinter()
        }

        addButton(root, "PRINT STENCIL") {
            printImage()
        }

        addButton(root, "RESET IMAGE") {
            result = original
            showImage()
        }

        setContentView(root)
    }

    private fun addButton(
        parent: LinearLayout,
        label: String,
        action: () -> Unit
    ) {
        val button = Button(this).apply {
            text = label
            textSize = 13f
            setTextColor(Color.BLACK)
            setBackgroundColor(Color.rgb(0, 210, 175))
            setOnClickListener { action() }
        }

        parent.addView(
            button,
            LinearLayout.LayoutParams(-1, 52).apply {
                setMargins(0, 5, 0, 5)
            }
        )
    }

    private fun process(mode: StencilProcessor.Mode) {
        val source = original ?: run {
            message("Upload a photo first")
            return
        }

        status.text = "Processing stencil..."

        executor.execute {
            try {
                val processed = StencilProcessor.process(
                    source, mode
                )

                runOnUiThread {
                    result = processed
                    showImage()
                    message("Stencil processing complete")
                }
            } catch (e: Exception) {
                runOnUiThread {
                    message("Processing failed: ${e.message}")
                }
            }
        }
    }

    private fun mirror() {
        val source = result ?: return

        val matrix = Matrix().apply {
            setScale(-1f, 1f)
        }

        result = Bitmap.createBitmap(
            source, 0, 0,
            source.width, source.height,
            matrix, true
        )

        showImage()
    }

    private fun showImage() {
        runOnUiThread {
            preview.setImageBitmap(result)
        }
    }

    private fun message(text: String) {
        runOnUiThread {
            status.text = text
            Toast.makeText(
                this, text, Toast.LENGTH_SHORT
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

            uri?.let {
                contentResolver.openOutputStream(it)?.use { stream ->
                    bitmap.compress(
                        Bitmap.CompressFormat.PNG, 100, stream
                    )
                }
                message("Saved to gallery")
            }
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
                100
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun selectPrinter() {
        if (!bluetoothPermissionGranted()) {
            requestBluetoothPermission()
            message("Allow Nearby Devices, then tap Connect again")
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
                message("Pair your printer in Android Bluetooth settings first")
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
                    message("Print data sent")
                }

            } catch (e: Exception) {
                runOnUiThread {
                    message(
                        "Bluetooth print failed: ${e.message}"
                    )
                }
            } finally {
                try {
                    socket?.close()
                } catch (_: Exception) {}
            }
        }
    }

    override fun onDestroy() {
        executor.shutdown()
        super.onDestroy()
    }
}
