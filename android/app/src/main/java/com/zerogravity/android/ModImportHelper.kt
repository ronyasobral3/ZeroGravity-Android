package com.zerogravity.android

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

object ModImportHelper {

    data class ImportResult(val ok: Boolean, val count: Int, val message: String)

    fun importTexturePackZip(context: Context, uri: Uri, userDir: File): ImportResult {
        val texturesRoot = File(userDir, "Load/Textures").apply { mkdirs() }
        var extracted = 0
        return try {
            context.contentResolver.openInputStream(uri)?.use { rawIn ->
                ZipInputStream(rawIn).use { zis ->
                    val rootCanonical = texturesRoot.canonicalPath
                    val buf = ByteArray(64 * 1024)
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val name = entry.name.replace('\\', '/').trimStart('/')
                        if (name.isNotEmpty() && !name.contains("..")) {
                            // Strip redundant leading "Textures/" or "Load/Textures/" if present
                            val cleanName = when {
                                name.startsWith("Load/Textures/", ignoreCase = true) ->
                                    name.substring("Load/Textures/".length)
                                name.startsWith("Textures/", ignoreCase = true) ->
                                    name.substring("Textures/".length)
                                else -> name
                            }
                            if (cleanName.isNotEmpty()) {
                                val outFile = File(texturesRoot, cleanName)
                                if (outFile.canonicalPath.startsWith(rootCanonical)) {
                                    if (entry.isDirectory) {
                                        outFile.mkdirs()
                                    } else {
                                        outFile.parentFile?.mkdirs()
                                        FileOutputStream(outFile).use { fos ->
                                            while (true) {
                                                val n = zis.read(buf)
                                                if (n <= 0) break
                                                fos.write(buf, 0, n)
                                            }
                                        }
                                        extracted++
                                    }
                                }
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            } ?: return ImportResult(false, 0, "Não foi possível abrir o arquivo .zip.")

            if (extracted == 0) {
                ImportResult(false, 0, "Nenhum arquivo encontrado dentro do .zip.")
            } else {
                ImportResult(true, extracted, "$extracted arquivos extraídos em Load/Textures/.")
            }
        } catch (e: Exception) {
            ImportResult(false, extracted, e.message ?: "Erro ao extrair .zip.")
        }
    }

    fun importPatchIni(context: Context, uri: Uri, userDir: File): ImportResult {
        val gameSettingsDir = File(userDir, "GameSettings").apply { mkdirs() }
        var fileName = queryDisplayName(context, uri) ?: "RS9E8P.ini"
        if (!fileName.endsWith(".ini", ignoreCase = true)) {
            fileName = "$fileName.ini"
        }
        val safeName = File(fileName).name
        val dest = File(gameSettingsDir, safeName)
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { output ->
                    input.copyTo(output)
                }
            } ?: return ImportResult(false, 0, "Não foi possível abrir o arquivo .ini.")
            ImportResult(true, 1, "Patch salvo em GameSettings/$safeName.")
        } catch (e: Exception) {
            ImportResult(false, 0, e.message ?: "Erro ao importar .ini.")
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (_: Exception) {
            null
        }
    }
}
