package com.github.barteksc.pdfviewer

import android.app.Activity
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AccessibilityTest {
    @Test
    fun readsTextNavigatesPagesAndClearsRecycledDocuments() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val bytes = ByteArrayOutputStream().use { output ->
            val document = PdfDocument()
            try {
                listOf("First accessible page", "Second accessible page").forEachIndexed { index, text ->
                    val page = document.startPage(PdfDocument.PageInfo.Builder(300, 400, index + 1).create())
                    page.canvas.drawText(text, 20f, 40f, Paint().apply { textSize = 16f })
                    document.finishPage(page)
                }
                document.writeTo(output)
            } finally {
                document.close()
            }
            output.toByteArray()
        }
        lateinit var view: PDFView
        val loaded = CountDownLatch(1)
        var failure: Throwable? = null
        val scenario = ActivityScenario.launch(PdfTestActivity::class.java)
        scenario.onActivity { activity ->
            view = PDFView(activity, null)
            activity.setContentView(view)
            view.fromBytes(bytes).onLoad { loaded.countDown() }.onError {
                failure = it
                loaded.countDown()
            }.load()
        }
        assertTrue("PDF did not finish loading", loaded.await(15, TimeUnit.SECONDS))
        failure?.let { throw AssertionError("PDF failed to load", it) }
        try {
            instrumentation.runOnMainSync {
                val first = view.createAccessibilityNodeInfo()
                assertTrue("Missing PDF text: ${first.text}", first.text?.toString().orEmpty().contains("First accessible page"))
                assertTrue(first.isScrollable)
                assertFalse(first.actionList.contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD))
            }
            val event = instrumentation.uiAutomation.executeAndWaitForEvent(
                {
                    instrumentation.runOnMainSync {
                        assertTrue(view.performAccessibilityAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, null))
                    }
                },
                { it.eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED && it.fromIndex == 1 },
                10000
            )
            assertEquals(2, event.itemCount)
            instrumentation.runOnMainSync {
                assertEquals(1, view.currentPage)
                val second = view.createAccessibilityNodeInfo()
                assertTrue(second.text?.toString().orEmpty().contains("Second accessible page"))
                assertFalse(second.actionList.contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD))
                assertTrue(view.performAccessibilityAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD, null))
                assertEquals(0, view.currentPage)
                view.recycle()
                val recycled = view.createAccessibilityNodeInfo()
                assertFalse(recycled.text?.toString().orEmpty().contains("accessible page"))
                assertFalse(recycled.isScrollable)
            }
        } finally {
            instrumentation.runOnMainSync { view.recycle() }
            scenario.close()
        }
    }
}

class PdfTestActivity : Activity()
