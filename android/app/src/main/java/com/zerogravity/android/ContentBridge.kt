package com.zerogravity.android

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.Log

/**
 * Native bridge invoked by Dolphin's IOFile/DirectIOFile via native_bridge.cpp
 * so Android SAF content:// URIs open directly via POSIX file descriptors with zero copy.
 */
object ContentBridge {
    private const val TAG = "ZeroGravityContent"

    @Volatile
    private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun canOpenDirectly(uri: Uri): Boolean {
        val ctx = appContext ?: return false
        return try {
            ctx.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                pfd.statSize != 0L
            } ?: false
        } catch (e: Exception) {
            Log.w(TAG, "Direct FD check failed for $uri: ${e.message}")
            false
        }
    }

    @JvmStatic
    fun openFd(uriStr: String, mode: String): Int {
        val ctx = appContext ?: return -1
        return try {
            val safeMode = mode.ifBlank { "r" }
            val pfd = ctx.contentResolver.openFileDescriptor(Uri.parse(uriStr), safeMode) ?: return -1
            pfd.detachFd()
        } catch (e: Exception) {
            Log.w(TAG, "openFd($uriStr, $mode) failed: ${e.message}")
            -1
        }
    }

    @JvmStatic
    fun getSizeAndIsDirectory(uriStr: String): Long {
        val ctx = appContext ?: return -1L
        val uri = Uri.parse(uriStr)
        try {
            ctx.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.SIZE, DocumentsContract.Document.COLUMN_MIME_TYPE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    if (mimeIdx >= 0 && !cursor.isNull(mimeIdx)) {
                        if (cursor.getString(mimeIdx) == DocumentsContract.Document.MIME_TYPE_DIR) {
                            return -2L
                        }
                    }
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        val sz = cursor.getLong(sizeIdx)
                        if (sz >= 0L) return sz
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "query size($uriStr) failed: ${e.message}")
        }
        return try {
            ctx.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                pfd.statSize
            } ?: -1L
        } catch (e: Exception) {
            Log.w(TAG, "statSize($uriStr) failed: ${e.message}")
            -1L
        }
    }

    @JvmStatic
    fun getDisplayName(uriStr: String): String {
        val ctx = appContext ?: return ""
        val uri = Uri.parse(uriStr)
        try {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0 && !c.isNull(idx)) {
                        return c.getString(idx) ?: ""
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "getDisplayName($uriStr) failed: ${e.message}")
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: ""
    }

    @JvmStatic
    fun delete(uriStr: String): Boolean = false
}
