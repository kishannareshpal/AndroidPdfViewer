package com.github.barteksc.pdfviewer.util

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import androidx.core.graphics.createBitmap
import io.legere.pdfiumandroid.PdfDocument
import io.legere.pdfiumandroid.PdfPage
import io.legere.pdfiumandroid.util.Size
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** The part of a page to leave out on each side, relative to the size of the whole page. */
internal data class PageMargins(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    private val keptWidth get() = 1 - left - right
    private val keptHeight get() = 1 - top - bottom

    fun crop(pageSize: Size) = Size(
        (pageSize.width * keptWidth).roundToInt(),
        (pageSize.height * keptHeight).roundToInt(),
    )

    /** Where the whole page goes for its kept part to fill [kept]. */
    fun wholePage(kept: Rect): Rect {
        val width = kept.width() / keptWidth
        val height = kept.height() / keptHeight
        val x = (kept.left - left * width).roundToInt()
        val y = (kept.top - top * height).roundToInt()
        return Rect(x, y, x + width.roundToInt(), y + height.roundToInt())
    }

    companion object {
        val NONE = PageMargins(0f, 0f, 0f, 0f)

        /** Any smaller, and the thin lines of scanned tables go missing. */
        private const val SAMPLE_WIDTH = 640
        private const val DARKEST_BLANK = 245

        /** Relative to the width of the page. */
        private const val KEPT_MARGIN = 0.02f

        /** Every page loses the same width, as they are all shown at one scale. */
        fun blankAround(document: PdfDocument, pages: Collection<Int>): Map<Int, PageMargins> {
            val blank = pages.associateWith { page -> document.openPage(page).use(::blankAround) }
            val found = blank.values.filterNotNull()
            if (found.isEmpty()) return emptyMap()

            val left = found.minOf { it.left }
            val right = found.minOf { it.right }
            return blank.mapValues { (_, margins) ->
                PageMargins(left, margins?.top ?: 0f, right, margins?.bottom ?: 0f)
            }
        }

        /** Nothing for a blank page. */
        private fun blankAround(page: PdfPage): PageMargins? {
            val pageWidth = page.getPageWidthPoint()
            val pageHeight = page.getPageHeightPoint()
            if (pageWidth <= 0 || pageHeight <= 0) return null

            val width = SAMPLE_WIDTH
            val height = max(1, width * pageHeight / pageWidth)
            val content = contentBounds(page, width, height) ?: return null

            val kept = KEPT_MARGIN * width
            return PageMargins(
                left = max(0f, content.left - kept) / width,
                top = max(0f, content.top - kept) / height,
                right = max(0f, width - content.right - kept) / width,
                bottom = max(0f, height - content.bottom - kept) / height,
            )
        }

        private fun contentBounds(page: PdfPage, width: Int, height: Int): Rect? {
            val sample = createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val pixels = IntArray(width * height)
            try {
                page.renderPageBitmap(sample, 0, 0, width, height, renderAnnot = true)
                sample.getPixels(pixels, 0, width, 0, 0, width, height)
            } finally {
                sample.recycle()
            }

            val content = Rect(width, height, 0, 0)
            for (y in 0..<height) {
                for (x in 0..<width) {
                    if (isBlank(pixels[y * width + x])) continue
                    content.left = min(content.left, x)
                    content.top = min(content.top, y)
                    content.right = max(content.right, x + 1)
                    content.bottom = max(content.bottom, y + 1)
                }
            }
            return content.takeUnless { it.isEmpty }
        }

        private fun isBlank(color: Int): Boolean {
            val brightness =
                (Color.red(color) * 299 + Color.green(color) * 587 + Color.blue(color) * 114) / 1000
            return brightness >= DARKEST_BLANK
        }
    }
}
