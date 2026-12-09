package com.myPage.pdfGenerator.utils

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File

object CommonUtil {

    fun openPdf(context: Context, packageName: String, file: File) {
        com.myPage.pdfGenerator.Activity.FileViewerActivity.start(context, file)
    }

    fun sharePdf(context: Context, packageName: String, file: File) {
        if (!file.exists() || file.length() == 0L) {
            Toast.makeText(context, "File is missing or empty", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val uri = FileProvider.getUriForFile(context, "${packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Share PDF"))
        } catch (e: Exception) {
            Toast.makeText(context, "Unable to share file: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    fun deletePdf(context: Context, file: File): Boolean {
        val ok = file.delete()
        if (ok) {
            Toast.makeText(context, "Deleted", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "Delete failed", Toast.LENGTH_SHORT).show()
        }
        return ok
    }

    fun downloadPdfToDownloads(context: Context, file: File): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, file.name)
                put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                put(
                    MediaStore.Downloads.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/PDFMaker"
                )
            }

            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            if (uri == null) {
                Toast.makeText(context, "Download failed", Toast.LENGTH_SHORT).show()
                return false
            }

            return try {
                val outStream = resolver.openOutputStream(uri)
                if (outStream == null) {
                    resolver.delete(uri, null, null)
                    Toast.makeText(context, "Download failed", Toast.LENGTH_SHORT).show()
                    false
                } else {
                    outStream.use { out ->
                        file.inputStream().use { input -> input.copyTo(out) }
                    }
                    Toast.makeText(context, "Saved to Downloads/PDFMaker", Toast.LENGTH_SHORT).show()
                    true
                }
            } catch (e: Exception) {
                try {
                    resolver.delete(uri, null, null)
                } catch (_: Exception) {}
                Toast.makeText(context, "Download failed: ${e.message ?: "Storage error"}", Toast.LENGTH_SHORT).show()
                false
            }
        }
        return false // for pre-Q, we handle it via ActivityResultContracts
    }

    fun keepOnlyLatestPdfs(context: Context, maxKeep: Int = 6) {
        val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS), "PDFMaker")
        if (!dir.exists()) return

        val files = dir.listFiles { f ->
            f.isFile && f.name.endsWith(".pdf", ignoreCase = true)
        }?.sortedByDescending { it.lastModified() } ?: return

        if (files.size <= maxKeep) return

        // delete older (index maxKeep .. end)
        files.drop(maxKeep).forEach { it.delete() }
    }

    fun getFileNameFromUri(context: Context, uri: Uri): String {
        var name = ""
        if (uri.scheme == "content") {
            try {
                context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (index != -1 && cursor.moveToFirst()) {
                        name = cursor.getString(index).orEmpty()
                    }
                }
            } catch (_: Exception) {}
        }
        if (name.isBlank()) {
            name = uri.lastPathSegment?.substringAfterLast('/').orEmpty()
        }
        return name
    }

    fun getFileBaseName(context: Context, uri: Uri, fallback: String = "converted"): String {
        val fullName = getFileNameFromUri(context, uri)
        val baseName = if (fullName.contains('.')) {
            fullName.substringBeforeLast('.')
        } else {
            fullName
        }
        return baseName.trim().ifEmpty { fallback }
    }

    fun getUriFileSize(context: Context, uri: Uri): Long {
        var size = -1L
        if (uri.scheme == "content") {
            try {
                context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                    val sizeIndex = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
                    if (sizeIndex != -1 && cursor.moveToFirst() && !cursor.isNull(sizeIndex)) {
                        size = cursor.getLong(sizeIndex)
                    }
                }
            } catch (_: Exception) {}
        }
        if (size <= 0L) {
            try {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    val s = pfd.statSize
                    if (s > 0L) size = s
                }
            } catch (_: Exception) {}
        }
        if (size <= 0L) {
            try {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val available = stream.available().toLong()
                    if (available > 0L) size = available
                }
            } catch (_: Exception) {}
        }
        return if (size > 0L) size else 0L
    }
}
