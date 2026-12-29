package com.ankidrive.app

import com.ankidrive.app.service.CarTextSplitter
import org.junit.Assert.assertEquals
import org.junit.Test

class CarTextSplitterTest {

    @Test
    fun `short text stays in the title`() {
        assertEquals(CarTextSplitter.Lines("Which current produces phase 0?", ""), CarTextSplitter.split("Which current produces phase 0?"))
    }

    @Test
    fun `long text continues in the subtitle at a word boundary`() {
        val text = "Which current produces PHASE 0 of the SA nodal action potential, and which channel carries it?"
        val lines = CarTextSplitter.split(text, titleChars = 40)
        assertEquals("Which current produces PHASE 0 of the SA", lines.title)
        assertEquals("nodal action potential, and which channel carries it?", lines.subtitle)
        assertEquals(text, lines.title + " " + lines.subtitle)
    }

    @Test
    fun `line breaks are flattened`() {
        assertEquals(CarTextSplitter.Lines("L-type Ca channels", ""), CarTextSplitter.split("L-type\nCa   channels"))
    }

    @Test
    fun `a single very long word is cut at the limit`() {
        val lines = CarTextSplitter.split("a".repeat(50), titleChars = 20)
        assertEquals("a".repeat(20), lines.title)
        assertEquals("a".repeat(30), lines.subtitle)
    }
}
