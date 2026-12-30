package com.github.barteksc.pdfviewer

import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.widget.FrameLayout
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.legere.pdfiumandroid.PdfiumCore
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PDFViewLifecycleTest {
    private lateinit var scenario: ActivityScenario<PdfTestActivity>
    private lateinit var view: PDFView

    @Before
    fun showView() {
        scenario = ActivityScenario.launch(PdfTestActivity::class.java)
    }

    @After
    fun close() {
        onMain { view.recycle() }
        scenario.close()
    }

    @Test
    fun showsADocumentThatLoadedBeforeTheViewHadRoom() {
        val rendered = CountDownLatch(1)
        place(width = 0, height = HEIGHT)
        load(pdf(pages = 3), defaultPage = 1) { rendered.countDown() }

        assertTrue("Rendered without any room", !rendered.await(1, TimeUnit.SECONDS))
        resize(WIDTH, HEIGHT)

        assertTrue("Stayed blank once it had room", rendered.await(WAIT_SECONDS, TimeUnit.SECONDS))
        onMain { assertEquals(1, view.currentPage) }
    }

    @Test
    fun keepsTheReadingPlaceWhenTheViewLosesItsRoomForAWhile() {
        val rendered = CountDownLatch(1)
        place(WIDTH, HEIGHT)
        load(pdf(pages = 5)) { rendered.countDown() }
        assertTrue(rendered.await(WAIT_SECONDS, TimeUnit.SECONDS))
        onMain { view.jumpTo(3) }
        val place = onMain { view.currentYOffset }

        resize(0, 0)
        resize(WIDTH, HEIGHT)

        onMain { assertEquals(place, view.currentYOffset, 1f) }
    }

    @Test
    fun survivesClosingWhilePagesAreBeingDrawn() {
        val heavy = pdf(pages = 12, linesPerPage = 1500)
        place(WIDTH, HEIGHT)

        repeat(CLOSINGS) { round ->
            val loaded = CountDownLatch(1)
            load(heavy, onLoad = { loaded.countDown() })
            assertTrue("Round $round did not load", loaded.await(WAIT_SECONDS, TimeUnit.SECONDS))
            closeWhileDrawingWaitsForPdfium()
        }
    }

    private fun closeWhileDrawingWaitsForPdfium() {
        val closed = CountDownLatch(1)
        synchronized(PdfiumCore.lock) {
            Thread.sleep(20)
            view.post {
                view.recycle()
                closed.countDown()
            }
            Thread.sleep(20)
        }
        assertTrue("Closing got stuck", closed.await(WAIT_SECONDS, TimeUnit.SECONDS))
    }

    @Test
    fun showsADocumentWhenTheViewLostItsRoomWhileLoading() {
        val loaded = CountDownLatch(1)
        val rendered = CountDownLatch(1)
        place(WIDTH, HEIGHT)
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        synchronized(PdfiumCore.lock) {
            load(pdf(pages = 3), defaultPage = 1, onLoad = { loaded.countDown() }) { rendered.countDown() }
            resize(0, HEIGHT)
        }
        assertTrue(loaded.await(WAIT_SECONDS, TimeUnit.SECONDS))

        resize(WIDTH, HEIGHT)

        assertTrue("Stayed blank once it had room", rendered.await(WAIT_SECONDS, TimeUnit.SECONDS))
        onMain { assertEquals(1, view.currentPage) }
    }

    @Test
    fun survivesPaddingThatLeavesNoRoomForPages() {
        val loaded = CountDownLatch(1)
        place(WIDTH, HEIGHT)
        onMain {
            view.fromBytes(pdf(pages = 3))
                .contentPadding(left = WIDTH, right = WIDTH)
                .onLoad { loaded.countDown() }
                .load()
        }
        assertTrue(loaded.await(WAIT_SECONDS, TimeUnit.SECONDS))
        resize(WIDTH / 2, HEIGHT)
    }

    private fun place(width: Int, height: Int) = scenario.onActivity { activity ->
        view = PDFView(activity, null)
        activity.setContentView(FrameLayout(activity).apply {
            addView(view, FrameLayout.LayoutParams(width, height))
        })
    }

    private fun resize(width: Int, height: Int) {
        onMain { view.layoutParams = FrameLayout.LayoutParams(width, height) }
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
    }

    private fun load(
        bytes: ByteArray,
        defaultPage: Int = 0,
        onLoad: () -> Unit = {},
        onRender: () -> Unit = {},
    ) = onMain {
        view.fromBytes(bytes)
            .defaultPage(defaultPage)
            .onLoad { onLoad() }
            .onRender { onRender() }
            .load()
    }

    private fun <T> onMain(action: () -> T): T {
        var result: Result<T>? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync { result = runCatching(action) }
        return result!!.getOrThrow()
    }

    private fun pdf(pages: Int, linesPerPage: Int = 1): ByteArray {
        val document = PdfDocument()
        val paint = Paint().apply { color = Color.BLACK }
        repeat(pages) { index ->
            val page = document.startPage(PdfDocument.PageInfo.Builder(300, 400, index + 1).create())
            repeat(linesPerPage) { line ->
                page.canvas.drawLine(0f, line % 400f, 300f, (line * 7) % 400f, paint)
            }
            page.canvas.drawText("Page ${index + 1}", 20f, 40f, paint)
            document.finishPage(page)
        }
        return ByteArrayOutputStream().also(document::writeTo).toByteArray().also { document.close() }
    }

    private companion object {
        const val WIDTH = 600
        const val HEIGHT = 900
        const val WAIT_SECONDS = 15L
        const val CLOSINGS = 60
    }
}
