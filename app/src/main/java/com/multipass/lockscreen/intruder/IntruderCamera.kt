package com.multipass.lockscreen.intruder

import android.content.ContentValues
import android.content.Context
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Size
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Intruder trap: on failed unlock attempts, snaps BURST_COUNT photos with the front camera
 * and saves them into MediaStore under a tagged album ("MultiPass Intruders") so they show
 * up as a normal gallery folder — plus a timestamp/device tag in the image description.
 *
 * Camera2 is used directly (no external lib) to stay light on the Spark 30C's 2 GB RAM.
 */
class IntruderCamera(private val context: Context) {

    private val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val mainHandler = Handler(Looper.getMainLooper())

    fun captureBurst(reason: String, onDone: (List<String>) -> Unit) {
        val camId = frontCameraId() ?: run { onDone(emptyList()); return }
        val paths = ArrayList<String>()

        @Suppress("MissingPermission")
        manager.openCamera(camId, object : CameraDevice.StateCallback() {
            override fun onOpened(device: CameraDevice) {
                startBurst(manager, device, reason, paths) { list -> device.close(); onDone(list) }
            }
            override fun onDisconnected(device: CameraDevice) { device.close(); onDone(paths) }
            override fun onError(device: CameraDevice, error: Int) {
                device.close(); onDone(paths)
            }
        }, mainHandler)
    }

    private fun startBurst(
        mgr: CameraManager, device: CameraDevice, reason: String, paths: MutableList<String>,
        done: (MutableList<String>) -> Unit
    ) {
        val size = chooseSize(mgr.getCameraCharacteristics(device.id))
        val reader = ImageReader.newInstance(size.width, size.height,
            android.graphics.ImageFormat.JPEG, BURST_COUNT + 2)

        var remaining = BURST_COUNT
        val finish = { if (remaining <= 0) done(paths) }

        reader.setOnImageAvailableListener({ r ->
            val image = r.acquireNextImage() ?: return@setOnImageAvailableListener
            try {
                val buf = image.planes[0].buffer
                val bytes = ByteArray(buf.remaining()).also { buf.get(it) }
                val name = "intruder_${ts()}_${paths.size + 1}.jpg"
                val uri = saveToGallery(bytes, name, reason)
                uri?.let { paths.add(it.toString()) }
            } finally {
                image.close()
                remaining--
                finish()
            }
        }, mainHandler)

        val template = device.createCaptureRequest(android.hardware.camera2.CameraDevice.TEMPLATE_PREVIEW).apply {
            addTarget(reader.surface)
            set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
        }

        device.createCaptureSession(
            listOf(reader.surface),
            object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(session: CameraCaptureSession) {
                    repeat(BURST_COUNT) {
                        session.capture(template.build(), object : CameraCaptureSession.CaptureCallback() {}, mainHandler)
                    }
                    // Safety net in case no images arrive (e.g. permission oddity on HiOS).
                    mainHandler.postDelayed({ if (remaining > 0) { remaining = 0; done(paths) } }, 6_000)
                }
                override fun onConfigureFailed(session: CameraCaptureSession) { done(paths) }
            }, mainHandler
        )
    }

    private fun saveToGallery(jpeg: ByteArray, name: String, reason: String): android.net.Uri? {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/MultiPass Intruders")
            put(MediaStore.Images.Media.DATE_TAKEN, System.currentTimeMillis())
            // Tag line visible in gallery info panel: when, why, attempt count context.
            put(MediaStore.Images.Media.DESCRIPTION,
                "MultiPass intruder capture | ${ts()} | $reason | device=${android.os.Build.MODEL}")
        }
        val uri = context.contentResolver.insert(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
        ) ?: return null
        context.contentResolver.openOutputStream(uri)?.use { out -> out.write(jpeg) }
        return uri
    }

    private fun frontCameraId(): String? = runCatching {
        manager.cameraIdList.firstOrNull { id ->
            manager.getCameraCharacteristics(id)
                .get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT
        } ?: manager.cameraIdList.firstOrNull()
    }.getOrNull()

    private fun chooseSize(chars: CameraCharacteristics): Size {
        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val sizes = map?.getOutputSizes(android.graphics.ImageFormat.JPEG) ?: emptyArray()
        return sizes.filter { it.width * it.height <= 1920 * 1080 }
            .maxByOrNull { it.width * it.height } ?: Size(1280, 720)
    }

    private fun ts() = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

    companion object { const val BURST_COUNT = 4 }
}
