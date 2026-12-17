package com.hariom.attendancetracker.data.remote

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.Log
import com.hariom.attendancetracker.BuildConfig
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Result of preprocessing a user-selected image or PDF into a [PreparedImage].
 */
data class PreparedTimetableFile(
    val displayName: String,
    val sourceMimeType: String,
    val preparedImage: PreparedImage,
    val pdfPageCount: Int = 1,
    val selectedPdfPage: Int = 0
)

/**
 * Pure threshold & dimension decision helpers for timetable image preprocessing.
 */
object TimetablePreprocessorPolicy {
    const val MAX_ORIGINAL_BYTES: Int = 2_621_440 // 2.5 MB (2.5 * 1024 * 1024)
    const val TARGET_MAX_SIDE_PX: Int = 2048
    const val JPEG_QUALITY: Int = 90

    /**
     * Preserves original bytes when size <= 2.5 MB, longest side <= 2048 px,
     * and EXIF orientation does not require rotation/flipping.
     */
    fun shouldPreserveOriginalImage(
        sizeBytes: Int,
        width: Int,
        height: Int,
        requiresExifTransform: Boolean = false
    ): Boolean {
        if (sizeBytes <= 0 || width <= 0 || height <= 0) return false
        if (requiresExifTransform) return false
        return sizeBytes <= MAX_ORIGINAL_BYTES && max(width, height) <= TARGET_MAX_SIDE_PX
    }

    /**
     * Computes proportional dimensions so the longest side becomes [maxSidePx] when downscaling,
     * never shrinking an image below [maxSidePx] if it exceeded it.
     */
    fun computeScaledDimensions(
        width: Int,
        height: Int,
        maxSidePx: Int = TARGET_MAX_SIDE_PX
    ): Pair<Int, Int> {
        if (width <= 0 || height <= 0) return maxSidePx to maxSidePx
        val longest = max(width, height)
        if (longest <= maxSidePx) return width to height
        val scale = maxSidePx.toDouble() / longest.toDouble()
        val targetW = (width * scale).roundToInt().coerceAtLeast(1)
        val targetH = (height * scale).roundToInt().coerceAtLeast(1)
        return targetW to targetH
    }

    /**
     * Computes proportional dimensions for rendering a PDF page at ~[targetWidthPx] width.
     */
    fun computePdfRenderDimensions(
        pageWidthPts: Int,
        pageHeightPts: Int,
        targetWidthPx: Int = TARGET_MAX_SIDE_PX
    ): Pair<Int, Int> {
        if (pageWidthPts <= 0 || pageHeightPts <= 0) return targetWidthPx to targetWidthPx
        val scale = targetWidthPx.toDouble() / pageWidthPts.toDouble()
        val targetW = targetWidthPx
        val targetH = (pageHeightPts * scale).roundToInt().coerceAtLeast(1)
        return targetW to targetH
    }

    fun computeInSampleSize(width: Int, height: Int, maxSidePx: Int = TARGET_MAX_SIDE_PX): Int {
        var inSampleSize = 1
        var halfW = width / 2
        var halfH = height / 2
        while (max(halfW / inSampleSize, halfH / inSampleSize) >= maxSidePx) {
            inSampleSize *= 2
        }
        return inSampleSize
    }
}

/**
 * Abstraction for loading and preprocessing a user-picked timetable image or PDF.
 */
interface TimetableFilePreprocessor {
    suspend fun prepareFromUri(uri: Uri, pdfPageIndex: Int = 0): PreparedTimetableFile
}

/**
 * Android [TimetableFilePreprocessor] running all I/O, bitmap decoding, EXIF rotation,
 * scaling, PDF rendering onto white backgrounds, and compression on [Dispatchers.IO].
 */
class AndroidTimetableFilePreprocessor(
    private val context: Context
) : TimetableFilePreprocessor {

    override suspend fun prepareFromUri(uri: Uri, pdfPageIndex: Int): PreparedTimetableFile =
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            val displayName = resolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else {
                    null
                }
            } ?: uri.lastPathSegment ?: "timetable"

            val rawMimeType = (resolver.getType(uri) ?: inferMimeType(displayName)).lowercase()
            val rawBytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw IOException("Could not open the selected file.")
            if (rawBytes.isEmpty()) {
                throw IllegalArgumentException("The selected file is empty.")
            }

            if (rawMimeType == "application/pdf") {
                preparePdf(displayName, rawBytes, pdfPageIndex)
            } else if (rawMimeType.startsWith("image/")) {
                prepareImage(displayName, rawMimeType, rawBytes)
            } else {
                throw IllegalArgumentException(
                    "Unsupported file type ($rawMimeType). Please select an image or PDF."
                )
            }
        }

    private fun prepareImage(
        displayName: String,
        mimeType: String,
        rawBytes: ByteArray
    ): PreparedTimetableFile {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        val rawWidth = bounds.outWidth
        val rawHeight = bounds.outHeight
        if (rawWidth <= 0 || rawHeight <= 0) {
            throw IllegalArgumentException("Could not decode the selected image.")
        }

        val exifOrientation = readExifOrientation(rawBytes)
        val requiresExifTransform = exifOrientation != ExifInterface.ORIENTATION_NORMAL &&
            exifOrientation != ExifInterface.ORIENTATION_UNDEFINED

        if (TimetablePreprocessorPolicy.shouldPreserveOriginalImage(
                sizeBytes = rawBytes.size,
                width = rawWidth,
                height = rawHeight,
                requiresExifTransform = requiresExifTransform
            )
        ) {
            val preserved = PreparedImage(
                bytes = rawBytes,
                mimeType = normalizeSupportedImageMime(mimeType),
                width = rawWidth,
                height = rawHeight
            )
            logPreparedDimensions(displayName, preserved, preservedOriginal = true)
            return PreparedTimetableFile(
                displayName = displayName,
                sourceMimeType = mimeType,
                preparedImage = preserved
            )
        }

        val sampleSize = TimetablePreprocessorPolicy.computeInSampleSize(rawWidth, rawHeight)
        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }

        var decoded: Bitmap? = null
        var oriented: Bitmap? = null
        var scaled: Bitmap? = null
        try {
            decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOptions)
                ?: throw IllegalArgumentException("Failed to decode image bytes.")

            oriented = applyExifOrientation(decoded, exifOrientation)
            val (targetW, targetH) = TimetablePreprocessorPolicy.computeScaledDimensions(
                width = oriented.width,
                height = oriented.height
            )
            scaled = if (oriented.width != targetW || oriented.height != targetH) {
                Bitmap.createScaledBitmap(oriented, targetW, targetH, true)
            } else {
                oriented
            }

            val outputBytes = ByteArrayOutputStream().use { baos ->
                scaled.compress(
                    Bitmap.CompressFormat.JPEG,
                    TimetablePreprocessorPolicy.JPEG_QUALITY,
                    baos
                )
                baos.toByteArray()
            }

            val prepared = PreparedImage(
                bytes = outputBytes,
                mimeType = "image/jpeg",
                width = scaled.width,
                height = scaled.height
            )
            logPreparedDimensions(displayName, prepared, preservedOriginal = false)
            return PreparedTimetableFile(
                displayName = displayName,
                sourceMimeType = mimeType,
                preparedImage = prepared
            )
        } finally {
            if (scaled != null && scaled !== oriented && scaled !== decoded) {
                scaled.recycle()
            }
            if (oriented != null && oriented !== decoded) {
                oriented.recycle()
            }
            decoded?.recycle()
        }
    }

    private fun preparePdf(
        displayName: String,
        rawBytes: ByteArray,
        requestedPageIndex: Int
    ): PreparedTimetableFile {
        val tempFile = File.createTempFile("tt_pdf_", ".pdf", context.cacheDir)
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        var page: PdfRenderer.Page? = null
        var bitmap: Bitmap? = null

        try {
            tempFile.writeBytes(rawBytes)
            pfd = ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(pfd)
            val pageCount = renderer.pageCount
            if (pageCount <= 0) {
                throw IllegalArgumentException("The selected PDF has no pages.")
            }

            val safePageIndex = requestedPageIndex.coerceIn(0, pageCount - 1)
            page = renderer.openPage(safePageIndex)
            val (targetW, targetH) = TimetablePreprocessorPolicy.computePdfRenderDimensions(
                pageWidthPts = page.width,
                pageHeightPts = page.height
            )

            bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
            Canvas(bitmap).drawColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

            val pngBytes = ByteArrayOutputStream().use { baos ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, baos)
                baos.toByteArray()
            }

            val (finalBytes, finalMime) = if (pngBytes.size <= TimetablePreprocessorPolicy.MAX_ORIGINAL_BYTES) {
                pngBytes to "image/png"
            } else {
                val jpegBytes = ByteArrayOutputStream().use { baos ->
                    bitmap.compress(
                        Bitmap.CompressFormat.JPEG,
                        TimetablePreprocessorPolicy.JPEG_QUALITY,
                        baos
                    )
                    baos.toByteArray()
                }
                jpegBytes to "image/jpeg"
            }

            val prepared = PreparedImage(
                bytes = finalBytes,
                mimeType = finalMime,
                width = targetW,
                height = targetH
            )
            logPreparedDimensions(displayName, prepared, preservedOriginal = false)
            return PreparedTimetableFile(
                displayName = displayName,
                sourceMimeType = "application/pdf",
                preparedImage = prepared,
                pdfPageCount = pageCount,
                selectedPdfPage = safePageIndex
            )
        } finally {
            bitmap?.recycle()
            runCatching { page?.close() }
            runCatching { renderer?.close() }
            runCatching { pfd?.close() }
            runCatching { tempFile.delete() }
        }
    }

    private fun readExifOrientation(bytes: ByteArray): Int = runCatching {
        ByteArrayInputStream(bytes).use { stream ->
            ExifInterface(stream).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

    private fun applyExifOrientation(source: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.preScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.preScale(-1f, 1f)
            }
            else -> return source
        }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    private fun inferMimeType(displayName: String): String = when {
        displayName.endsWith(".pdf", ignoreCase = true) -> "application/pdf"
        displayName.endsWith(".png", ignoreCase = true) -> "image/png"
        displayName.endsWith(".webp", ignoreCase = true) -> "image/webp"
        else -> "image/jpeg"
    }

    private fun normalizeSupportedImageMime(mime: String): String = when (mime.lowercase()) {
        "image/png", "image/webp", "image/jpeg" -> mime.lowercase()
        "image/jpg" -> "image/jpeg"
        else -> "image/jpeg"
    }

    private fun logPreparedDimensions(
        displayName: String,
        prepared: PreparedImage,
        preservedOriginal: Boolean
    ) {
        if (BuildConfig.DEBUG) {
            Log.d(
                TAG,
                "Prepared '$displayName': ${prepared.width}x${prepared.height}, " +
                    "${prepared.bytes.size} bytes (${prepared.mimeType}, preservedOriginal=$preservedOriginal)"
            )
        }
    }

    companion object {
        private const val TAG = "TimetablePreprocessor"
    }
}
