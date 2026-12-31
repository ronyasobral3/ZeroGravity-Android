package com.zerogravity.android

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.util.Log
import android.view.PixelCopy
import android.view.SurfaceView
import java.io.File
import java.io.FileOutputStream
import kotlin.concurrent.thread

object StateThumbHelper {
    private const val TAG = "ZeroGravityAndroid"

    fun getThumbFile(context: Context, slot: Int): File {
        val extDir = context.getExternalFilesDir(null) ?: context.filesDir
        val dir = File(extDir, "user/StateSaves").apply { mkdirs() }
        return File(dir, "slot_${slot}.jpg")
    }

    fun captureThumbnail(
        surfaceReady: Boolean,
        surfaceView: SurfaceView,
        handler: Handler,
        onDone: (Bitmap?) -> Unit
    ) {
        if (!surfaceReady || Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            onDone(null)
            return
        }
        try {
            val bmp = Bitmap.createBitmap(384, 216, Bitmap.Config.ARGB_8888)
            PixelCopy.request(surfaceView, bmp, { result ->
                if (result == PixelCopy.SUCCESS) {
                    onDone(bmp)
                } else {
                    bmp.recycle()
                    onDone(null)
                }
            }, handler)
        } catch (e: Exception) {
            Log.w(TAG, "PixelCopy thumbnail failed: ${e.message}")
            onDone(null)
        }
    }

    fun saveThumbnailToDisk(context: Context, slot: Int, bmp: Bitmap?) {
        if (bmp == null || bmp.isRecycled) return
        val copy = bmp.copy(Bitmap.Config.ARGB_8888, false) ?: return
        val outFile = getThumbFile(context, slot)
        thread(name = "SaveThumbThread") {
            try {
                FileOutputStream(outFile).use { fos ->
                    copy.compress(Bitmap.CompressFormat.JPEG, 85, fos)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to write slot $slot thumbnail: ${e.message}")
            } finally {
                copy.recycle()
            }
        }
    }
}
