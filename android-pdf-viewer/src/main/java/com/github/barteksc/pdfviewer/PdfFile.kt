/**
 * Copyright 2017 Bartosz Schiller
 *
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.github.barteksc.pdfviewer

import android.graphics.Rect
import android.graphics.RectF
import android.util.SizeF
import com.github.barteksc.pdfviewer.exception.PageRenderingException
import com.github.barteksc.pdfviewer.util.FitPolicy
import com.github.barteksc.pdfviewer.util.PageMargins
import com.github.barteksc.pdfviewer.util.PageSizeCalculator
import io.legere.pdfiumandroid.PdfDocument
import io.legere.pdfiumandroid.PdfPage
import io.legere.pdfiumandroid.util.Size
import kotlin.math.max

internal class PdfFile(
    private var pdfDocument: PdfDocument,
    private val pageFitPolicy: FitPolicy,
    viewSize: Size,
    /**
     * The pages the user want to display in order
     * (ex: 0, 2, 2, 8, 8, 1, 1, 1)
     */
    private var originalUserPages: IntArray?,
    /** True if dualPageMode is on */
    private val showTwoPages: Boolean,
    /** True if scrolling is vertical, else it's horizontal  */
    private val isVertical: Boolean,
    /** Fixed spacing between pages in pixels  */
    private val spacingPx: Int,
    private val contentPadding: Rect,
    /** Calculate spacing automatically so each page fits on it's own in the center of the view  */
    private val autoSpacing: Boolean,
    /**
     * True if every page should fit separately according to the FitPolicy,
     * else the largest page fits and other pages scale relatively
     */
    private val fitEachPage: Boolean,
    private val isLandscape: Boolean,
    private val density: Int,
    cropMargins: Boolean,
) {
    var pagesCount = originalUserPages?.size ?: pdfDocument.getPageCount()
        private set

    /** What to leave out of each document page */
    private val pageMargins: Map<Int, PageMargins> = if (cropMargins) {
        PageMargins.blankAround(pdfDocument, (0..<pagesCount).map(::documentPage).distinct())
    } else {
        emptyMap()
    }

    /** Original page sizes, without their cropped margins  */
    private val originalPageSizes: MutableList<Size> = ArrayList()

    /** Scaled page sizes  */
    private val pageSizes: MutableList<SizeF> = ArrayList()

    /** Opened pages with indicator whether opening was successful  */
    private val openedPages = LinkedHashMap<Int, PdfPage>()

    /** Page with maximum width  */
    private var originalMaxWidthPageSize = Size(0, 0)

    /** Page with maximum height  */
    private var originalMaxHeightPageSize = Size(0, 0)

    /** Scaled page with maximum height  */
    private var maxHeightPageSize: SizeF? = SizeF(0f, 0f)

    /** Scaled page with maximum width  */
    private var maxWidthPageSize: SizeF? = SizeF(0f, 0f)

    /** Calculated offsets for pages  */
    private val pageOffsets: MutableList<Float> = ArrayList()

    /** Calculated auto spacing for pages  */
    private val pageSpacing: MutableList<Float> = ArrayList()

    /** Calculated document length (width or height, depending on swipe mode)  */
    private var documentLength = 0f

    private val lock = Any()
    private var isDisposed = false

    init {
        setup(viewSize)
    }

    private fun setup(viewSize: Size) {
        for (i in 0..<pagesCount) {
            val pageSize = pdfDocument.openPage(documentPage(i)).use { page ->
                marginsOf(i).crop(page.getPageSize(density))
            }
            if (pageSize.width > originalMaxWidthPageSize.width) {
                originalMaxWidthPageSize = pageSize
            }
            if (pageSize.height > originalMaxHeightPageSize.height) {
                originalMaxHeightPageSize = pageSize
            }
            originalPageSizes.add(pageSize)
        }

        recalculatePageSizes(viewSize)
    }

    /**
     * Call after view size change to recalculate page sizes, offsets and document length
     *
     * @param viewSize new size of changed view
     */
    fun recalculatePageSizes(viewSize: Size) {
        pageSizes.clear()

        val availableWidth = viewSize.width - (contentPadding.left + contentPadding.right).toInt()
        val availableHeight = viewSize.height - (contentPadding.top + contentPadding.bottom).toInt()

        val availableSize = Size(
            max(0, availableWidth),
            max(0, availableHeight)
        )

        val calculator = PageSizeCalculator(
            pageFitPolicy, originalMaxWidthPageSize,
            originalMaxHeightPageSize, availableSize, fitEachPage
        )

        maxWidthPageSize = calculator.optimalMaxWidthPageSize
        maxHeightPageSize = calculator.optimalMaxHeightPageSize

        for (size in originalPageSizes) {
            pageSizes.add(calculator.calculate(size, showTwoPages, isLandscape))
        }
        if (autoSpacing) {
            prepareAutoSpacing(viewSize)
        }
        prepareDocLen()
        preparePagesOffset()
    }

    fun getPageSize(pageIndex: Int): SizeF {
        val docPage = documentPage(pageIndex)
        if (docPage < 0) {
            return SizeF(0f, 0f)
        }
        return pageSizes[pageIndex]
    }

    fun getScaledPageSize(pageIndex: Int, zoom: Float): SizeF {
        val size = getPageSize(pageIndex)
        return SizeF(size.width * zoom, size.height * zoom)
    }

    val maxPageSize: SizeF?
        /**
         * get page size with biggest dimension (width in vertical mode and height in horizontal mode)
         *
         * @return size of page
         */
        get() = if (isVertical) maxWidthPageSize else maxHeightPageSize

    val maxPageWidth: Float
        get() = this.maxPageSize!!.width + contentPadding.left + contentPadding.right

    val maxPageHeight: Float
        get() = this.maxPageSize!!.height + contentPadding.top + contentPadding.bottom

    private fun prepareAutoSpacing(viewSize: Size) {
        pageSpacing.clear()
        for (i in 0..<this.pagesCount) {
            val pageSize = pageSizes[i]
            var spacing = max(
                0f,
                if (isVertical) viewSize.height - pageSize.height else viewSize.width - pageSize.width
            )
            if (i < this.pagesCount - 1) {
                spacing += spacingPx.toFloat()
            }
            pageSpacing.add(spacing)
        }
    }

    private fun prepareDocLen() {
        var length = 0f
        for (i in 0 until this.pagesCount) {
            val pageSize = pageSizes[i]
            length += if (isVertical) pageSize.height else pageSize.width

            if (autoSpacing) {
                length += pageSpacing[i]
            } else if (i < this.pagesCount - 1) {
                length += spacingPx.toFloat()
            }
        }

        length += if (this.isVertical) {
            contentPadding.top + contentPadding.bottom
        } else {
            contentPadding.left + contentPadding.right
        }

        documentLength = length
    }

    private fun preparePagesOffset() {
        pageOffsets.clear()
        var offset = if (this.isVertical) {
            contentPadding.top.toFloat()
        } else {
            contentPadding.left.toFloat()
        }

        for (i in 0..<this.pagesCount) {
            val pageSize = pageSizes[i]
            val size = if (isVertical) pageSize.height else pageSize.width
            if (autoSpacing) {
                offset += pageSpacing[i] / 2f
                if (i == 0) {
                    offset -= spacingPx / 2f
                } else if (i == this.pagesCount - 1) {
                    offset += spacingPx / 2f
                }
                pageOffsets.add(offset)
                offset += size + pageSpacing[i] / 2f
            } else {
                pageOffsets.add(offset)
                offset += size + spacingPx
            }
        }
    }

    fun getPaddingStart(): Int {
        return if (isVertical) contentPadding.top else contentPadding.left
    }

    fun getDocLen(zoom: Float): Float {
        return documentLength * zoom
    }

    /**
     * Get the page's height if swiping vertical, or width if swiping horizontal.
     */
    fun getPageLength(pageIndex: Int, zoom: Float): Float {
        val size = getPageSize(pageIndex)
        return (if (isVertical) size.height else size.width) * zoom
    }

    fun getPageSpacing(pageIndex: Int, zoom: Float): Float {
        val spacing = (if (autoSpacing) pageSpacing[pageIndex] else spacingPx.toFloat())
        return spacing * zoom
    }

    /** Get primary page offset, that is Y for vertical scroll and X for horizontal scroll  */
    fun getPageOffset(pageIndex: Int, zoom: Float): Float {
        val docPage = documentPage(pageIndex)
        if (docPage < 0) {
            return 0f
        }
        return pageOffsets[pageIndex] * zoom
    }

    /** Get secondary page offset, that is X for vertical scroll and Y for horizontal scroll  */
    fun getSecondaryPageOffset(pageIndex: Int, zoom: Float): Float {
        val pageSize = getPageSize(pageIndex)
        if (isVertical) {
            val availableWidth = maxPageWidth - (contentPadding.left + contentPadding.right)
            val centeringOffset = (availableWidth - pageSize.width) / 2
            return zoom * (contentPadding.left + centeringOffset)
        } else {
            val availableHeight = maxPageHeight - (contentPadding.top + contentPadding.bottom)
            val centeringOffset = (availableHeight - pageSize.height) / 2
            return zoom * (contentPadding.top + centeringOffset)
        }
    }

    fun getPageAtOffset(offset: Float, zoom: Float): Int {
        var currentPage = 0

        val padding = if (this.isVertical) {
            contentPadding.top
        } else {
            contentPadding.left
        }

        for (i in 0..<this.pagesCount) {
            val off = (pageOffsets[i] - padding) * zoom - getPageSpacing(i, zoom) / 2f
            if (off >= offset) {
                break
            }
            currentPage++
        }
        return if (--currentPage >= 0) currentPage else 0
    }

    /**
     * Keeps [dispose] from closing the document under [action], and gives nothing once it is closed.
     * PDFium's own lock is not enough, as it checks that the document is open before waiting for it.
     */
    fun <T> whileOpen(action: () -> T): T? = synchronized(lock) {
        if (isDisposed) null else action()
    }

    @Throws(PageRenderingException::class)
    fun getOrOpenPage(pageIndex: Int): PdfPage {
        val docPage = documentPage(pageIndex)
        if (docPage < 0) {
            throw IndexOutOfBoundsException("pageIndex $pageIndex mapped to docPage $docPage")
        }

        synchronized(lock) {
            return openedPages[docPage] ?: try {
                val page = pdfDocument.openPage(docPage)
                openedPages[docPage] = page
                page
            } catch (e: Exception) {
                openedPages.remove(docPage)
                throw PageRenderingException(pageIndex, e)
            } finally {
                if (openedPages.size > 5) {
                    openedPages.keys.take(openedPages.size - 5).forEach { pageKey ->
                        openedPages.remove(pageKey)?.close()
                    }
                }
            }
        }
    }

    fun pageHasError(pageIndex: Int): Boolean {
        val docPage = documentPage(pageIndex)
        return !openedPages.containsKey(docPage)
    }

    val metaData: PdfDocument.Meta
        get() {
            return pdfDocument.getDocumentMeta()
        }

    val bookmarks: List<PdfDocument.Bookmark>
        get() {
            return pdfDocument.getTableOfContents()
        }

    fun getPageLinks(pageIndex: Int): List<PdfDocument.Link> {
        return whileOpen { getOrOpenPage(pageIndex).getPageLinks() }.orEmpty()
    }

    fun mapRectToDevice(
        pageIndex: Int,
        startX: Int,
        startY: Int,
        sizeX: Int,
        sizeY: Int,
        rect: RectF,
    ): RectF {
        val page = wholePage(pageIndex, Rect(startX, startY, startX + sizeX, startY + sizeY))
        return whileOpen {
            RectF(
                getOrOpenPage(pageIndex)
                    .mapRectToDevice(page.left, page.top, page.width(), page.height(), 0, rect)
            )
        } ?: RectF()
    }

    private fun marginsOf(pageIndex: Int): PageMargins =
        pageMargins[documentPage(pageIndex)] ?: PageMargins.NONE

    /** Where the whole page goes for what is left of it after cropping to fill [cropped]. */
    fun wholePage(pageIndex: Int, cropped: Rect): Rect = marginsOf(pageIndex).wholePage(cropped)

    fun dispose() {
        synchronized(lock) {
            if (isDisposed) return
            isDisposed = true

            // PDFium ignores pages that are closed after their document, and never frees them.
            openedPages.values.forEach(PdfPage::close)
            openedPages.clear()
            pdfDocument.close()
        }
    }

    /**
     * Given the UserPage number, this method restrict it
     * to be sure it's an existing page. It takes care of
     * using the user defined pages if any.
     *
     * @param userPage A page number.
     * @return A restricted valid page number (example : -2 => 0)
     */
    fun determineValidPageNumberFrom(userPage: Int): Int {
        if (userPage <= 0) {
            return 0
        }
        if (originalUserPages != null) {
            if (userPage >= originalUserPages!!.size) {
                return originalUserPages!!.size - 1
            }
        } else {
            if (userPage >= this.pagesCount) {
                return this.pagesCount - 1
            }
        }
        return userPage
    }

    /** False when the view, or what its padding leaves of it, has no room for pages. */
    val hasRoomForPages: Boolean
        get() = maxWidthPageSize.hasArea && maxHeightPageSize.hasArea

    fun documentPage(userPage: Int): Int {
        var documentPage = userPage
        if (originalUserPages != null) {
            if (userPage < 0 || userPage >= originalUserPages!!.size) {
                return -1
            } else {
                documentPage = originalUserPages!![userPage]
            }
        }

        if (documentPage < 0 || userPage >= this.pagesCount) {
            return -1
        }

        return documentPage
    }
}

internal val SizeF?.hasArea: Boolean
    get() = this != null && width > 0 && height > 0
