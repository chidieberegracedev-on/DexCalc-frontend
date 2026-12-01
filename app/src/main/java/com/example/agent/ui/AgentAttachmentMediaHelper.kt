package com.example.agent.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.content.FileProvider
import android.graphics.Matrix
import android.media.ExifInterface
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID

/**
 * Media, thumbnail, camera FileProvider, and temporary document viewer helpers for Part B / Spec v1.2 attachments.
 * Uses only app-private cache storage + Android FileProvider (zero broad storage permissions).
 * Preserves full aspect ratio with EXIF orientation applied and never crops images.
 */
object AgentAttachmentMediaHelper {

    const val MAX_THUMBNAIL_BYTES = 512 * 1024 // 512 KiB
    const val MAX_OVERSIZED_IMAGE_LONG_SIDE_PX = 2048
    private const val MAX_THUMBNAIL_DIMENSION_PX = 480
    private const val PREVIEW_CACHE_MAX_AGE_MILLIS = 30L * 60L * 1000L // 30 minutes

    fun fileProviderAuthority(context: Context): String = "${context.packageName}.fileprovider"

    /**
     * Reads EXIF orientation from image bytes and applies the corresponding rotation/flip
     * transformation to [bitmap] without cropping. Returns the original [bitmap] if orientation
     * is normal or unavailable.
     */
    fun applyExifOrientation(bitmap: Bitmap, imageBytes: ByteArray): Bitmap {
        val orientation = runCatching {
            ByteArrayInputStream(imageBytes).use { input ->
                ExifInterface(input).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
                matrix.setRotate(180f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(-90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
            else -> return bitmap
        }

        return runCatching {
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (rotated !== bitmap) {
                bitmap.recycle()
            }
            rotated
        }.getOrDefault(bitmap)
    }

    /**
     * Decodes [bytes] proportionally to fit within [maxDimPx] (no cropping) with EXIF orientation applied.
     */
    fun decodeBitmapWithExifOrientation(bytes: ByteArray, maxDimPx: Int): Bitmap? {
        if (bytes.isEmpty()) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val rawW = bounds.outWidth
            val rawH = bounds.outHeight
            if (rawW <= 0 || rawH <= 0) return null

            var sampleSize = 1
            while ((rawW / sampleSize) > maxDimPx * 2 || (rawH / sampleSize) > maxDimPx * 2) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts) ?: return null
            val oriented = applyExifOrientation(decoded, bytes)
            val scaled = scaleBitmapToMaxDimension(oriented, maxDimPx)
            if (scaled !== oriented) {
                oriented.recycle()
            }
            scaled
        }.getOrNull()
    }

    /**
     * Proportionally shrinks an oversized image to fit within [maxLongSidePx] and [maxBytes]
     * with EXIF orientation applied and strictly NO cropping.
     */
    fun shrinkImageProportionally(
        rawBytes: ByteArray,
        maxBytes: Long,
        maxLongSidePx: Int = MAX_OVERSIZED_IMAGE_LONG_SIDE_PX
    ): ByteArray? {
        if (rawBytes.isEmpty()) return null
        return runCatching {
            val bitmap = decodeBitmapWithExifOrientation(rawBytes, maxLongSidePx) ?: return null
            try {
                var quality = 92
                while (quality >= 40) {
                    val out = ByteArrayOutputStream()
                    if (bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)) {
                        val candidate = out.toByteArray()
                        if (candidate.isNotEmpty() && candidate.size.toLong() <= maxBytes) {
                            return candidate
                        }
                    }
                    quality -= 8
                }
                null
            } finally {
                bitmap.recycle()
            }
        }.getOrNull()
    }

    /**
     * Creates a temp JPEG file inside `cacheDir/agent_camera/` and returns both the file and
     * its FileProvider `content://` URI for `ActivityResultContracts.TakePicture()`.
     */
    fun createCameraCaptureFileAndUri(context: Context): Pair<File, Uri>? {
        return runCatching {
            val dir = File(context.cacheDir, "agent_camera").apply { mkdirs() }
            purgeExpiredFilesInDir(dir)
            val file = File(dir, "Camera_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.jpg")
            val uri = FileProvider.getUriForFile(context, fileProviderAuthority(context), file)
            file to uri
        }.getOrNull()
    }

    /**
     * Generates a compact JPEG preview thumbnail (strictly <= [maxBytes], default 512 KiB):
     * - Images (image MIME types): applies EXIF orientation, downscales proportionally to max 480px (no crop), compresses to JPEG.
     * - PDFs (`application/pdf`): renders page 1 onto a clean white background using Android's `PdfRenderer`.
     * - All other types or unrenderable files: returns `null` safely so the upload falls back cleanly.
     */
    fun generateUploadThumbnailJpeg(
        bytes: ByteArray,
        mimeType: String,
        localFilePath: String? = null,
        cacheDir: File? = null,
        maxBytes: Int = MAX_THUMBNAIL_BYTES
    ): ByteArray? {
        if (bytes.isEmpty()) return null
        val cleanMime = mimeType.substringBefore(';').trim().lowercase(Locale.US)
        return when {
            cleanMime.startsWith("image/") -> generateImageThumbnailJpeg(bytes, maxBytes)
            cleanMime == "application/pdf" -> generatePdfFirstPageThumbnailJpeg(bytes, localFilePath, cacheDir, maxBytes)
            else -> null
        }
    }

    private fun generateImageThumbnailJpeg(bytes: ByteArray, maxBytes: Int): ByteArray? {
        return runCatching {
            val scaled = decodeBitmapWithExifOrientation(bytes, MAX_THUMBNAIL_DIMENSION_PX) ?: return null
            try {
                compressBitmapUnderLimit(scaled, maxBytes)
            } finally {
                scaled.recycle()
            }
        }.getOrNull()
    }

    private fun generatePdfFirstPageThumbnailJpeg(
        bytes: ByteArray,
        localFilePath: String?,
        cacheDir: File?,
        maxBytes: Int
    ): ByteArray? {
        var tempPdf: File? = null
        return runCatching {
            val pdfFile = localFilePath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0L }
                ?: run {
                    val parent = cacheDir ?: return null
                    val f = File(parent, "thumb_pdf_${UUID.randomUUID()}.pdf")
                    FileOutputStream(f).use { it.write(bytes) }
                    tempPdf = f
                    f
                }
            ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (renderer.pageCount <= 0) return null
                    renderer.openPage(0).use { page ->
                        val pageW = page.width.coerceAtLeast(1)
                        val pageH = page.height.coerceAtLeast(1)
                        val scale = minOf(
                            MAX_THUMBNAIL_DIMENSION_PX.toFloat() / pageW.toFloat(),
                            MAX_THUMBNAIL_DIMENSION_PX.toFloat() / pageH.toFloat(),
                            1.5f
                        )
                        val targetW = (pageW * scale).toInt().coerceIn(96, MAX_THUMBNAIL_DIMENSION_PX)
                        val targetH = (pageH * scale).toInt().coerceIn(96, MAX_THUMBNAIL_DIMENSION_PX)
                        val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                        try {
                            Canvas(bmp).drawColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            compressBitmapUnderLimit(bmp, maxBytes)
                        } finally {
                            bmp.recycle()
                        }
                    }
                }
            }
        }.getOrNull().also {
            runCatching { tempPdf?.delete() }
        }
    }

    private fun scaleBitmapToMaxDimension(source: Bitmap, maxDim: Int): Bitmap {
        val w = source.width
        val h = source.height
        if (w <= maxDim && h <= maxDim) return source
        val scale = maxDim.toFloat() / maxOf(w, h).toFloat()
        val targetW = (w * scale).toInt().coerceAtLeast(1)
        val targetH = (h * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, targetW, targetH, true)
    }

    private fun compressBitmapUnderLimit(bitmap: Bitmap, maxBytes: Int): ByteArray? {
        var quality = 82
        while (quality >= 30) {
            val out = ByteArrayOutputStream()
            val ok = bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            if (ok) {
                val data = out.toByteArray()
                if (data.isNotEmpty() && data.size <= maxBytes) {
                    return data
                }
            }
            quality -= 12
        }
        return null
    }

    /**
     * Writes temporary cached bytes for [fileName] into `cacheDir/agent_doc_preview/`, cleans expired
     * previews, builds a FileProvider URI, and launches Android's system viewer (`Intent.ACTION_VIEW`).
     */
    fun writeTempPreviewFileAndBuildViewerIntent(
        context: Context,
        bytes: ByteArray,
        fileName: String,
        mimeType: String
    ): Result<Intent> {
        return runCatching {
            val dir = File(context.cacheDir, "agent_doc_preview").apply { mkdirs() }
            purgeExpiredFilesInDir(dir)

            val sanitizedName = sanitizeFileNameForCache(fileName, mimeType)
            val file = File(dir, sanitizedName)
            FileOutputStream(file).use { out ->
                out.write(bytes)
                out.flush()
            }
            val uri = FileProvider.getUriForFile(context, fileProviderAuthority(context), file)
            val resolvedMime = mimeType.substringBefore(';').trim().ifBlank { "application/octet-stream" }
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, resolvedMime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }

    /**
     * Opens a local or downloaded document in Android's native system viewer via FileProvider.
     */
    fun openDocumentWithSystemViewer(
        context: Context,
        bytes: ByteArray,
        fileName: String,
        mimeType: String
    ): Result<Unit> {
        val intentResult = writeTempPreviewFileAndBuildViewerIntent(context, bytes, fileName, mimeType)
        val viewIntent = intentResult.getOrElse { return Result.failure(it) }
        return runCatching {
            val chooser = Intent.createChooser(viewIntent, "Open $fileName").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(chooser)
        }
    }

    fun cleanupExpiredPreviewCache(context: Context) {
        runCatching {
            purgeExpiredFilesInDir(File(context.cacheDir, "agent_doc_preview"))
            purgeExpiredFilesInDir(File(context.cacheDir, "agent_camera"))
        }
    }

    private fun purgeExpiredFilesInDir(dir: File) {
        if (!dir.exists() || !dir.isDirectory) return
        val cutoff = System.currentTimeMillis() - PREVIEW_CACHE_MAX_AGE_MILLIS
        dir.listFiles()?.forEach { f ->
            if (f.isFile && f.lastModified() < cutoff) {
                runCatching { f.delete() }
            }
        }
    }

    private fun sanitizeFileNameForCache(fileName: String, mimeType: String): String {
        val cleaned = fileName.trim()
            .replace(Regex("[^a-zA-Z0-9._-]+"), "_")
            .trim('_')
            .take(80)
            .ifBlank { "document" }
        val hasExt = cleaned.contains('.') && cleaned.substringAfterLast('.').length in 1..6
        if (hasExt) return cleaned
        val fallbackExt = when (mimeType.substringBefore(';').trim().lowercase(Locale.US)) {
            "application/pdf" -> "pdf"
            "text/plain" -> "txt"
            "text/markdown" -> "md"
            "text/csv" -> "csv"
            "application/rtf" -> "rtf"
            "application/msword" -> "doc"
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "docx"
            "application/vnd.ms-excel" -> "xls"
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" -> "xlsx"
            "application/vnd.ms-powerpoint" -> "ppt"
            "application/vnd.openxmlformats-officedocument.presentationml.presentation" -> "pptx"
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/jpeg" -> "jpg"
            else -> "bin"
        }
        return "$cleaned.$fallbackExt"
    }
}
