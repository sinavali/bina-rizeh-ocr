package app.bina.ocr.documents

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

/** Bounded-memory document decoding for gallery images and PDF pages. */
class DocumentRenderer(private val resolver: ContentResolver) {
    suspend fun renderImage(uri: Uri, maxDimension: Int = 2200): Bitmap = withContext(Dispatchers.IO) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            ?: error("Cannot open selected image")
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Unsupported or corrupt image" }
        var sample = 1
        while (max(bounds.outWidth / sample, bounds.outHeight / sample) > maxDimension) sample *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: error("Cannot decode selected image")
    }

    suspend fun pdfPageCount(uri: Uri): Int = withContext(Dispatchers.IO) {
        openPdf(uri).use { it.pageCount }
    }

    suspend fun renderPdfPage(uri: Uri, pageIndex: Int, maxDimension: Int = 2200): Bitmap =
        withContext(Dispatchers.IO) {
            openPdf(uri).use { pdf ->
                require(pageIndex in 0 until pdf.pageCount) { "PDF page index out of range" }
                pdf.openPage(pageIndex).use { page ->
                    val scale = (maxDimension.toFloat() / max(page.width, page.height)).coerceAtMost(1.0f)
                    val width = (page.width * scale).roundToInt().coerceAtLeast(1)
                    val height = (page.height * scale).roundToInt().coerceAtLeast(1)
                    Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmap ->
                        bitmap.eraseColor(android.graphics.Color.WHITE)
                        page.render(bitmap, null, Matrix(), PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    }
                }
            }
        }

    private fun openPdf(uri: Uri): PdfRenderer {
        val descriptor: ParcelFileDescriptor =
            resolver.openFileDescriptor(uri, "r") ?: error("Cannot open PDF")
        return try {
            PdfRenderer(descriptor)
        } catch (error: Throwable) {
            descriptor.close()
            throw error
        }
    }
}
