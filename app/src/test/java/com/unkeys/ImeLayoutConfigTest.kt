package com.unkeys

import com.unkeys.data.ImeKeyItem
import com.unkeys.data.ImeKeyType
import com.unkeys.data.ImeLayoutConfig
import com.unkeys.data.ImeLayoutData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImeLayoutConfigTest {
    @Test
    fun defaultLayoutHasNoOverlapsAndStaysInBounds() {
        val layout = ImeLayoutConfig.defaultLayout()
        for (item in layout.items) {
            assertTrue(ImeLayoutConfig.isWithinBounds(item, layout.cols, layout.rows))
        }
        for (i in layout.items.indices) {
            for (j in i + 1 until layout.items.size) {
                assertFalse(ImeLayoutConfig.overlaps(layout.items[i], layout.items[j]))
            }
        }
    }

    @Test
    fun moveOrSwapSwapsTwoSingleCellKeys() {
        val layout = ImeLayoutData(
            cols = 4,
            rows = 2,
            heightDp = 240,
            items = listOf(
                ImeKeyItem(ImeKeyType.COMMA, col = 0, row = 0, colSpan = 1, rowSpan = 1),
                ImeKeyItem(ImeKeyType.PERIOD, col = 1, row = 0, colSpan = 1, rowSpan = 1),
            ),
        )
        val result = ImeLayoutConfig.moveOrSwap(layout, ImeKeyType.COMMA, targetCol = 1, targetRow = 0)
        assertNotNull(result)
        val (updated, swapped) = result!!
        assertTrue(swapped)
        val comma = updated.items.first { it.type == ImeKeyType.COMMA }
        val period = updated.items.first { it.type == ImeKeyType.PERIOD }
        assertEquals(1, comma.col)
        assertEquals(0, period.col)
    }

    @Test
    fun resizeGridClampsAndPreservesKeys() {
        val layout = ImeLayoutConfig.defaultLayout()
        val resized = ImeLayoutConfig.resizeGrid(layout, newCols = 5, newRows = 4)
        assertEquals(5, resized.cols)
        assertEquals(4, resized.rows)
        assertTrue(resized.items.all { ImeLayoutConfig.isWithinBounds(it, 5, 4) })
    }

    @Test
    fun defaultLayoutHasLanguageKeyDirectlyAboveQuote() {
        val layout = ImeLayoutConfig.defaultLayout()
        val language = layout.items.firstOrNull { it.type == ImeKeyType.LANGUAGE }
        val quote = layout.items.firstOrNull { it.type == ImeKeyType.QUOTE }
        assertNotNull(language)
        assertNotNull(quote)
        assertEquals(quote!!.col, language!!.col)
        assertEquals(quote.row - 1, language.row)
    }

    @Test
    fun encodeAndDecodeRoundTripIncludesLanguageKey() {
        val layout = ImeLayoutData(
            cols = 6,
            rows = 4,
            heightDp = 260,
            items = listOf(
                ImeKeyItem(ImeKeyType.MIC, col = 2, row = 0, colSpan = 2, rowSpan = 3),
                ImeKeyItem(ImeKeyType.LANGUAGE, col = 0, row = 0, colSpan = 1, rowSpan = 1),
            ),
        )
        val decoded = ImeLayoutConfig.decode(ImeLayoutConfig.encode(layout))
        assertEquals(layout, decoded)
    }
}
