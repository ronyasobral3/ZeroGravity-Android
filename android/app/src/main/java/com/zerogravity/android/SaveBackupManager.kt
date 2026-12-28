package com.zerogravity.android

import android.content.ContentResolver
import android.net.Uri
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object SaveBackupManager {

    private val ALLOWED_ROOTS = listOf("Wii/title", "StateSaves", "GC")

    fun exportSaves(
        contentResolver: ContentResolver,
        destUri: Uri,
        userDir: File
    ): Result<Int> = runCatching {
        val filesToPack = mutableListOf<Pair<File, String>>()
        for (relRoot in ALLOWED_ROOTS) {
            val rootDir = File(userDir, relRoot)
            if (!rootDir.exists() || !rootDir.isDirectory) continue
            rootDir.walkTopDown().forEach { file ->
                if (file.isFile) {
                    val rel = file.relativeTo(userDir).invariantSeparatorsPath
                    filesToPack.add(file to rel)
                }
            }
        }
        if (filesToPack.isEmpty()) {
            error(AppStrings.tr("Nenhum save encontrado para exportar ainda.", "No save files found to export yet."))
        }

        val out = contentResolver.openOutputStream(destUri)
            ?: error(AppStrings.tr("Não foi possível abrir o arquivo de destino.", "Could not open destination file."))
        var count = 0
        ZipOutputStream(BufferedOutputStream(out)).use { zos ->
            val buf = ByteArray(64 * 1024)
            for ((file, relPath) in filesToPack) {
                zos.putNextEntry(ZipEntry(relPath))
                file.inputStream().use { fis ->
                    while (true) {
                        val n = fis.read(buf)
                        if (n <= 0) break
                        zos.write(buf, 0, n)
                    }
                }
                zos.closeEntry()
                count++
            }
        }
        count
    }

    fun importSaves(
        contentResolver: ContentResolver,
        srcUri: Uri,
        userDir: File
    ): Result<Int> = runCatching {
        val inp = contentResolver.openInputStream(srcUri)
            ?: error(AppStrings.tr("Não foi possível abrir o arquivo .zip selecionado.", "Could not open selected .zip file."))
        val userCanonical = userDir.canonicalFile.path
        var count = 0
        val buf = ByteArray(64 * 1024)

        ZipInputStream(BufferedInputStream(inp)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                if (entry.isDirectory) {
                    zis.closeEntry()
                    continue
                }
                val normalized = entry.name.replace('\\', '/').trimStart('/')
                val allowed = ALLOWED_ROOTS.any { prefix ->
                    normalized.startsWith("$prefix/")
                }
                if (!allowed || normalized.contains("..")) {
                    zis.closeEntry()
                    continue
                }

                val targetFile = File(userDir, normalized).canonicalFile
                if (!targetFile.path.startsWith(userCanonical + File.separator)) {
                    zis.closeEntry()
                    continue
                }

                targetFile.parentFile?.mkdirs()
                targetFile.outputStream().use { fos ->
                    while (true) {
                        val n = zis.read(buf)
                        if (n <= 0) break
                        fos.write(buf, 0, n)
                    }
                }
                count++
                zis.closeEntry()
            }
        }
        if (count == 0) {
            error(AppStrings.tr("Nenhum arquivo de save válido encontrado dentro do .zip.", "No valid save files found inside the .zip."))
        }
        count
    }
}
