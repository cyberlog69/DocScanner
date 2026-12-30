package com.example.docscanner.service

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Manages all file I/O for scanned documents.
 * All files are stored in the app's private storage — no cloud, no external access.
 */
class FileStorageService(
    private val context: Context
) {
    private val documentsDir: File
        get() = File(context.filesDir, "documents").also { it.mkdirs() }

    private val thumbnailsDir: File
        get() = File(context.filesDir, "thumbnails").also { it.mkdirs() }

    /** Vault documents live outside `documents/` so they can be excluded from system transfer. */
    private val vaultDir: File
        get() = File(context.filesDir, "vault").also { it.mkdirs() }

    private val cacheDir: File
        get() = File(context.cacheDir, "scans").also { it.mkdirs() }

    /** Saves a bitmap as JPEG to the documents directory with custom compression quality. Returns the file path. */
    fun savePageImage(bitmap: Bitmap, documentId: String, pageIndex: Int, quality: Int = 92): String {
        val docDir = File(documentsDir, documentId).also { it.mkdirs() }
        var file = File(docDir, "page_${pageIndex}.jpg")
        var suffix = 1
        while (file.exists()) {
            file = File(docDir, "page_${pageIndex}_${suffix}.jpg")
            suffix++
        }
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(50, 100), out)
        }
        return file.absolutePath
    }

    /** Saves or overwrites a bitmap to a specific file path on disk. */
    fun saveBitmapToPath(bitmap: Bitmap, path: String, quality: Int = 95): Boolean {
        return try {
            val file = File(path)
            file.parentFile?.mkdirs()
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(50, 100), out)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    /** Saves a small thumbnail for the document list, preserving the original aspect ratio. */
    fun saveThumbnail(bitmap: Bitmap, documentId: String): String {
        val maxWidth = 300
        val maxHeight = 400
        val width = bitmap.width
        val height = bitmap.height
        val scale = minOf(maxWidth.toFloat() / width, maxHeight.toFloat() / height)
        val scaledWidth = (width * scale).toInt().coerceAtLeast(1)
        val scaledHeight = (height * scale).toInt().coerceAtLeast(1)
        val thumbnail = Bitmap.createScaledBitmap(bitmap, scaledWidth, scaledHeight, true)
        val file = File(thumbnailsDir, "${documentId}.jpg")
        FileOutputStream(file).use { out ->
            thumbnail.compress(Bitmap.CompressFormat.JPEG, 80, out)
        }
        if (thumbnail !== bitmap) thumbnail.recycle()
        return file.absolutePath
    }

    /** Saves a PDF file for a document. Returns the file path. */
    fun savePdf(data: ByteArray, documentId: String, fileName: String = "document.pdf"): String {
        val docDir = File(documentsDir, documentId).also { it.mkdirs() }
        val file = File(docDir, fileName)
        file.writeBytes(data)
        return file.absolutePath
    }

    /** Gets the PDF file for a document if it exists. */
    fun getPdfFile(pdfPath: String): File? {
        val file = File(pdfPath)
        return if (file.exists()) file else null
    }

    /**
     * Safely decodes a bitmap from file with power-of-2 subsampling to prevent OutOfMemoryError
     * on large 4K / 600 DPI document scans.
     */
    fun decodeSampledBitmap(path: String, reqWidth: Int = 4096, reqHeight: Int = 4096): Bitmap? {
        return try {
            val options = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            BitmapFactory.decodeFile(path, options)

            if (options.outWidth <= 0 || options.outHeight <= 0) return null

            var inSampleSize = 1
            val height = options.outHeight
            val width = options.outWidth

            if (height > reqHeight || width > reqWidth) {
                val halfHeight = height / 2
                val halfWidth = width / 2
                while ((halfHeight / inSampleSize) >= reqHeight && (halfWidth / inSampleSize) >= reqWidth) {
                    inSampleSize *= 2
                }
            }

            val decodeOptions = BitmapFactory.Options().apply {
                this.inSampleSize = inSampleSize
                this.inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeFile(path, decodeOptions)
        } catch (_: OutOfMemoryError) {
            try {
                val fallbackOptions = BitmapFactory.Options().apply {
                    inSampleSize = 4
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                BitmapFactory.decodeFile(path, fallbackOptions)
            } catch (_: Throwable) {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    /** Loads a bitmap from a file path with safe memory bounds. */
    fun loadBitmap(path: String, maxWidth: Int = 4096, maxHeight: Int = 4096): Bitmap? =
        decodeSampledBitmap(path, maxWidth, maxHeight)

    /** Creates a temporary file in cache for camera captures. */
    fun createTempImageFile(): File {
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return File(cacheDir, "SCAN_${timestamp}_${UUID.randomUUID()}.jpg")
    }

    /** Deletes all files for a document (images + PDF), whether stored in the library or the vault. */
    fun deleteDocumentFiles(documentId: String) {
        File(documentsDir, documentId).deleteRecursively()
        File(vaultDir, documentId).deleteRecursively()
        File(thumbnailsDir, "${documentId}.jpg").delete()
    }

    /** Directory holding a vault document's files (plaintext while the vault is unlocked). */
    fun getVaultDocumentDir(documentId: String): File = File(vaultDir, documentId).also { it.mkdirs() }

    /** Directory holding a non-vault document's files. */
    fun getDocumentDir(documentId: String): File = File(documentsDir, documentId).also { it.mkdirs() }

    /** Directory holding document thumbnails. */
    fun thumbnailsDirectory(): File = thumbnailsDir

    /** Deletes a single page image file. */
    fun deletePageFile(imagePath: String): Boolean {
        return try {
            val file = File(imagePath)
            if (file.exists()) file.delete() else false
        } catch (_: Exception) {
            false
        }
    }

    /** Rotates an image file on disk by [degrees] clockwise and saves it back safely. */
    fun rotateImageFile(imagePath: String, degrees: Float = 90f): Boolean {
        return try {
            val bitmap = decodeSampledBitmap(imagePath, reqWidth = 4096, reqHeight = 4096) ?: return false
            val matrix = android.graphics.Matrix().apply { postRotate(degrees) }
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            FileOutputStream(imagePath).use { out ->
                rotated.compress(Bitmap.CompressFormat.JPEG, 95, out)
            }
            if (rotated !== bitmap) rotated.recycle()
            bitmap.recycle()
            true
        } catch (_: Exception) {
            false
        }
    }

    /** Copies a page image file into another document's folder (used by split/merge). */
    fun copyPageToDocument(sourcePath: String, targetDocumentId: String, newPageIndex: Int): String? {
        return try {
            val source = File(sourcePath)
            if (!source.exists()) return null
            val docDir = File(documentsDir, targetDocumentId).also { it.mkdirs() }
            val target = File(docDir, "page_${newPageIndex}.jpg")
            source.copyTo(target, overwrite = true)
            target.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    /** Gets the total storage size in bytes occupied by a specific document's files (images + PDF + thumbnail). */
    fun getDocumentStorageBytes(documentId: String): Long {
        val docDir = File(documentsDir, documentId)
        val vaultDocDir = File(vaultDir, documentId)
        val thumb = File(thumbnailsDir, "${documentId}.jpg")
        val vaultThumb = File(vaultDocDir, "${documentId}.jpg")
        fun sizeOf(dir: File): Long =
            if (dir.exists()) dir.walkBottomUp().filter { it.isFile }.sumOf { it.length() } else 0L
        return sizeOf(docDir) + sizeOf(vaultDocDir) +
            (if (thumb.exists()) thumb.length() else 0L) +
            (if (vaultThumb.exists() && vaultThumb != thumb) vaultThumb.length() else 0L)
    }

    /** Gets a content URI via FileProvider for sharing. */
    fun getShareUri(context: Context, file: File): Uri {
        return androidx.core.content.FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    /** Returns the total storage used by the app in bytes (documents + vault + thumbnails). */
    fun getTotalStorageUsed(): Long {
        val docsBytes = if (documentsDir.exists()) {
            documentsDir.walkBottomUp().filter { it.isFile }.sumOf { it.length() }
        } else 0L
        val vaultBytes = if (vaultDir.exists()) {
            vaultDir.walkBottomUp().filter { it.isFile }.sumOf { it.length() }
        } else 0L
        val thumbsBytes = if (thumbnailsDir.exists()) {
            thumbnailsDir.walkBottomUp().filter { it.isFile }.sumOf { it.length() }
        } else 0L
        return docsBytes + vaultBytes + thumbsBytes
    }

    companion object {
        /** Formats byte count into a human-readable string like "1.2 MB" or "450 KB". */
        fun formatFileSize(bytes: Long): String {
            if (bytes <= 0) return "0 B"
            val units = arrayOf("B", "KB", "MB", "GB")
            val digitGroups = (Math.log10(bytes.toDouble()) / Math.log10(1024.0)).toInt().coerceIn(0, units.size - 1)
            return String.format(Locale.getDefault(), "%.1f %s", bytes / Math.pow(1024.0, digitGroups.toDouble()), units[digitGroups])
        }
    }
}
