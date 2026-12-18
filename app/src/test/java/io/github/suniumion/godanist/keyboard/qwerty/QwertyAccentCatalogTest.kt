package io.github.suniumion.godanist.keyboard.qwerty

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QwertyAccentCatalogTest {

    @Test
    fun returnsLowercaseAndUppercaseAccentVariants() {
        assertEquals(listOf('à', 'á', 'â', 'ä', 'æ', 'ã', 'å', 'ā'), QwertyAccentCatalog.variantsFor('a', false))
        assertEquals(listOf('À', 'Á', 'Â', 'Ä', 'Æ', 'Ã', 'Å', 'Ā'), QwertyAccentCatalog.variantsFor('a', true))
        assertEquals(listOf('è', 'é', 'ê', 'ë', 'ē', 'ė', 'ę'), QwertyAccentCatalog.variantsFor('e', false))
        assertEquals(listOf('ñ', 'ń', 'ň'), QwertyAccentCatalog.variantsFor('n', false))
        assertEquals(listOf('ô', 'ö', 'ò', 'ó', 'œ', 'ø', 'ō', 'õ'), QwertyAccentCatalog.variantsFor('o', false))
        assertEquals(listOf('û', 'ü', 'ù', 'ú', 'ū'), QwertyAccentCatalog.variantsFor('u', false))
        assertEquals(listOf('ç', 'ć', 'č'), QwertyAccentCatalog.variantsFor('c', false))
        assertEquals(listOf('ž', 'ź', 'ż'), QwertyAccentCatalog.variantsFor('z', false))
        assertEquals(listOf('ß', 'ś', 'š', 'ş'), QwertyAccentCatalog.variantsFor('s', false))
        assertEquals(listOf('ẞ', 'Ś', 'Š', 'Ş'), QwertyAccentCatalog.variantsFor('S', true))
    }

    @Test
    fun returnsEmptyForNonAccentedKeys() {
        assertTrue(QwertyAccentCatalog.variantsFor('q', false).isEmpty())
        assertTrue(QwertyAccentCatalog.variantsFor('w', true).isEmpty())
        assertTrue(QwertyAccentCatalog.variantsFor('x', false).isEmpty())
        assertTrue(QwertyAccentCatalog.variantsFor('1', false).isEmpty())
    }
}
