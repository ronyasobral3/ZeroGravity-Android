package com.zerogravity.android

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import java.io.File

data class SelectedGame(
    val pathOrUri: String,
    val displayName: String,
    val sizeBytes: Long
) {
    val isContentUri: Boolean get() = pathOrUri.startsWith("content://")
}

object GameFileHelper {
    private const val TAG = "ZeroGravityAndroid"

    fun findSavedGame(
        context: Context,
        intent: Intent?,
        gameDir: File,
        prefsName: String,
        keyGamePath: String,
        keyGameSize: String
    ): SelectedGame? {
        val intentPath = intent?.getStringExtra("game_path")
        if (!intentPath.isNullOrEmpty()) {
            if (intentPath.startsWith("content://")) {
                val uri = Uri.parse(intentPath)
                if (ContentBridge.canOpenDirectly(uri)) {
                    val name = ContentBridge.getDisplayName(intentPath).ifBlank { "game.rvz" }
                    val sz = ContentBridge.getSizeAndIsDirectory(intentPath).coerceAtLeast(0L)
                    return SelectedGame(intentPath, name, sz)
                }
            } else {
                val f = File(intentPath)
                if (f.exists() && f.isFile) return SelectedGame(f.absolutePath, f.name, f.length())
            }
        }
        val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        val savedPath = prefs.getString(keyGamePath, null)
        if (!savedPath.isNullOrEmpty()) {
            if (savedPath.startsWith("content://")) {
                val uri = Uri.parse(savedPath)
                if (ContentBridge.canOpenDirectly(uri)) {
                    val name = ContentBridge.getDisplayName(savedPath).ifBlank { "game.rvz" }
                    val sz = prefs.getLong(keyGameSize, -1L).takeIf { it > 0L }
                        ?: ContentBridge.getSizeAndIsDirectory(savedPath).coerceAtLeast(0L)
                    return SelectedGame(savedPath, name, sz)
                }
            } else {
                val f = File(savedPath)
                if (f.exists() && f.isFile) return SelectedGame(f.absolutePath, f.name, f.length())
            }
        }
        for (c in listOf("game.rvz", "game.iso", "game.wbfs", "sys/main.dol", "main.dol")) {
            val f = File(gameDir, c)
            if (f.exists() && f.isFile) return SelectedGame(f.absolutePath, f.name, f.length())
        }
        val found = gameDir.listFiles()?.firstOrNull {
            it.isFile && it.extension.lowercase() in setOf("rvz", "iso", "wbfs", "gcm", "dol")
        }
        return found?.let { SelectedGame(it.absolutePath, it.name, it.length()) }
    }

    fun copySysAssetsIfNeeded(context: Context, targetSysDir: File) {
        val marker = File(targetSysDir, ".copied_v1")
        if (marker.exists()) return
        try {
            copyAssetDir(context, "Sys", targetSysDir)
            marker.writeText("ok")
            Log.i(TAG, "Copied Dolphin Sys assets to ${targetSysDir.absolutePath}")
        } catch (e: Exception) {
            Log.w(TAG, "Could not copy Sys assets: ${e.message}")
        }
    }

    private fun copyAssetDir(context: Context, assetPath: String, destDir: File) {
        val entries = context.assets.list(assetPath) ?: return
        if (entries.isEmpty()) {
            destDir.parentFile?.mkdirs()
            context.assets.open(assetPath).use { input ->
                destDir.outputStream().use { output -> input.copyTo(output) }
            }
        } else {
            destDir.mkdirs()
            for (name in entries) {
                copyAssetDir(context, "$assetPath/$name", File(destDir, name))
            }
        }
    }
}
