package com.example.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.Log

class PdfRenderSession(private val context: Context, val uri: Uri) : AutoCloseable {
    private var pfd: ParcelFileDescriptor? = null
    private var renderer: PdfRenderer? = null
    var pageCount: Int = 0
        private set

    init {
        try {
            pfd = context.contentResolver.openFileDescriptor(uri, "r")
            pfd?.let {
                val pdfRenderer = PdfRenderer(it)
                renderer = pdfRenderer
                pageCount = pdfRenderer.pageCount
            }
        } catch (e: Exception) {
            Log.e("PdfRenderSession", "Failed to open PDF", e)
        }
    }

    fun renderPage(pageIndex: Int, targetWidthPx: Int): Bitmap? {
        val renderer = this.renderer ?: return null
        if (pageIndex < 0 || pageIndex >= pageCount) return null
        
        synchronized(renderer) {
            var page: PdfRenderer.Page? = null
            try {
                page = renderer.openPage(pageIndex)
                
                val safeTargetWidth = targetWidthPx.coerceAtLeast(1)

                // Keep the bitmap dimensions proportional after width capping.
                // Rendering a mismatched bitmap stretches pages and makes rotation/zoom feel off.
                val maxWidth = 1500
                val maxHeight = 2500
                val widthScale = minOf(1f, maxWidth.toFloat() / safeTargetWidth)
                val requestedScale = safeTargetWidth.toFloat() / page.width.toFloat()
                val heightAtRequestedWidth = page.height * requestedScale
                val heightScale = minOf(1f, maxHeight.toFloat() / heightAtRequestedWidth)
                val finalScale = requestedScale * minOf(widthScale, heightScale)
                val finalWidth = (page.width * finalScale).toInt().coerceAtLeast(1)
                val finalHeight = (page.height * finalScale).toInt().coerceAtLeast(1)

                val bitmap = Bitmap.createBitmap(finalWidth, finalHeight, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                canvas.drawColor(Color.WHITE) // Background is white for PDF readable views
                
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                return bitmap
            } catch (e: Exception) {
                Log.e("PdfRenderSession", "Error rendering page $pageIndex", e)
                return null
            } finally {
                try {
                    page?.close()
                } catch (e: Exception) {}
            }
        }
    }

    override fun close() {
        try {
            renderer?.close()
        } catch (e: Exception) {}
        try {
            pfd?.close()
        } catch (e: Exception) {}
        Log.d("PdfRenderSession", "PDF Session closed for $uri")
    }
}

object PdfMetadataHelper {
    fun getPdfMetadata(context: Context, uri: Uri): String {
        var name = "Untitled PDF"
        try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIndex != -1 && cursor.moveToFirst()) {
                    name = cursor.getString(nameIndex)
                }
            }
        } catch (e: Exception) {
            Log.e("PdfMetadata", "Failed to resolve PDF name", e)
        }
        
        if (name.endsWith(".pdf", ignoreCase = true)) {
            name = name.substring(0, name.length - 4)
        }
        return name
    }
}
