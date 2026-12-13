package io.github.suniumion.godanist.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KeyboardLayoutCatalogTest {

    @Test
    fun qwertyCatalogBuildsExpectedRowsAndDisplayLabels() {
        val enNoNum = QwertyLayoutCatalog.buildRows(QwertyMode.ENGLISH, showNumberRow = false)
        val enWithNum = QwertyLayoutCatalog.buildRows(QwertyMode.ENGLISH, showNumberRow = true)
        assertEquals(4, enNoNum.size)
        assertEquals(5, enWithNum.size)
        assertEquals('1', (enNoNum[0][0].action as QwertyKeyAction.CharKey).altUp)
        assertNull((enWithNum[1][0].action as QwertyKeyAction.CharKey).altUp)

        val romaji = QwertyLayoutCatalog.buildRows(QwertyMode.ROMAJI_JAPANESE, showNumberRow = false)
        assertEquals("ー", romaji[1].last().label)
        assertEquals("、", romaji[3][2].label)
        assertEquals("。", romaji[3][4].label)
        assertEquals(",", enNoNum[3][2].label)
        assertEquals(".", enNoNum[3][4].label)

        val qSpec = romaji[0][0]
        assertEquals("Q", QwertyLayoutCatalog.displayLabel(qSpec, QwertyMode.ROMAJI_JAPANESE, QwertyShiftState.OFF))
        assertEquals("q", QwertyLayoutCatalog.displayLabel(qSpec, QwertyMode.ENGLISH, QwertyShiftState.OFF))
        assertEquals("Q", QwertyLayoutCatalog.displayLabel(qSpec, QwertyMode.ENGLISH, QwertyShiftState.ONCE))
    }

    @Test
    fun flickCatalogBuildsJapaneseAndEnglishLayouts() {
        val jp = FlickLayoutCatalog.buildKeys(FlickKeyboardMode.JAPANESE)
        val en = FlickLayoutCatalog.buildKeys(FlickKeyboardMode.ENGLISH)

        assertEquals(20, jp.size)
        val jpRightCol = jp.filter { it.col == 4 }.sortedBy { it.row }
        assertEquals(4, jpRightCol.size)
        assertEquals(
            listOf(FlickCommand.BACKSPACE, FlickCommand.CURSOR_RIGHT, FlickCommand.SPACE, FlickCommand.ENTER),
            jpRightCol.map { (it.center.action as FlickSlotAction.Cmd).command },
        )

        assertEquals(19, en.size)
        val enEnter = en.first { it.isEnter }
        assertEquals(2, enEnter.rowSpan)
    }
}
