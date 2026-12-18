package io.github.suniumion.godanist.keyboard.flick

import org.junit.Assert.assertEquals
import org.junit.Test

class FlickLayoutCatalogTest {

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
