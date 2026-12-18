package io.github.suniumion.godanist.keyboard.godan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GodanConverterTest {

    private fun typeCodes(vararg codes: String): String {
        var composing = ""
        for (code in codes) {
            composing = GodanConverter.applyCode(composing, code)
        }
        return composing
    }

    @Test
    fun vowelsAndBasicConsonants() {
        assertEquals("あいうえお", typeCodes("a", "i", "u", "e", "o"))
        assertEquals("かきくけこ", typeCodes("k", "a", "k", "i", "k", "u", "k", "e", "k", "o"))
        assertEquals("がぎぐげご", typeCodes("g", "a", "g", "i", "g", "u", "g", "e", "g", "o"))
        assertEquals("さしすせそ", typeCodes("s", "a", "s", "i", "s", "u", "s", "e", "s", "o"))
        assertEquals("ざじずぜぞ", typeCodes("z", "a", "j", "i", "z", "u", "z", "e", "z", "o"))
        assertEquals("たちつてと", typeCodes("t", "a", "ch", "i", "t", "u", "t", "e", "t", "o"))
        assertEquals("だぢづでど", typeCodes("d", "a", "d", "i", "d", "u", "d", "e", "d", "o"))
        assertEquals("はひふへほ", typeCodes("h", "a", "h", "i", "h", "u", "h", "e", "h", "o"))
        assertEquals("ふぁふぃふふぇふぉ", typeCodes("f", "a", "f", "i", "f", "u", "f", "e", "f", "o"))
        assertEquals("ばびぶべぼ", typeCodes("b", "a", "b", "i", "b", "u", "b", "e", "b", "o"))
        assertEquals("ぱぴぷぺぽ", typeCodes("p", "a", "p", "i", "p", "u", "p", "e", "p", "o"))
        assertEquals("まみむめも", typeCodes("m", "a", "m", "i", "m", "u", "m", "e", "m", "o"))
        assertEquals("やゆよ", typeCodes("y", "a", "y", "u", "y", "o"))
        assertEquals("らりるれろ", typeCodes("r", "a", "r", "i", "r", "u", "r", "e", "r", "o"))
        assertEquals("わうぃううぇを", typeCodes("w", "a", "w", "i", "w", "u", "w", "e", "w", "o"))
        assertEquals("ゔぁゔぃゔゔぇゔぉ", typeCodes("v", "a", "v", "i", "v", "u", "v", "e", "v", "o"))
    }

    @Test
    fun pendingConsonantsRenderFullwidthLowercase() {
        assertEquals("ｋ", typeCodes("k"))
        assertEquals("ｓｈ", typeCodes("sh"))
        assertEquals("かｔｓ", typeCodes("k", "a", "t", "s"))
    }

    @Test
    fun palatalizedAndTwoTapForeignClusters() {
        assertEquals("きゃきゅきょ", typeCodes("ky", "a", "ky", "u", "ky", "o"))
        assertEquals("ぎゃぎゅぎょ", typeCodes("gy", "a", "gy", "u", "gy", "o"))
        assertEquals("しゃしゅしょ", typeCodes("sh", "a", "sh", "u", "sh", "o"))
        assertEquals("ちゃちゅちょ", typeCodes("ch", "a", "ch", "u", "ch", "o"))
        assertEquals("じゃじゅじょ", typeCodes("j", "a", "j", "u", "j", "o"))
        assertEquals("にゃにゅにょ", typeCodes("ny", "a", "ny", "u", "ny", "o"))
        assertEquals("りゃりゅりょ", typeCodes("ry", "a", "ry", "u", "ry", "o"))
        assertEquals("つぁてぃでゅとぅどぅ", typeCodes("t", "s", "a", "t", "h", "i", "d", "h", "u", "t", "w", "u", "d", "w", "u"))
        assertEquals("くぁぐぁうぁ", typeCodes("k", "w", "a", "g", "w", "a", "w", "h", "a"))
    }

    @Test
    fun vowelRimesSokuonNasalDiphthongs() {
        assertEquals("あっいっうっえっおっ", typeCodes("$", "%", "&", "=", "@"))
        assertEquals("あんいんうんえんおん", typeCodes("<", ">", "{", "}", "~"))
        assertEquals("あいううえいおう", typeCodes("A", "U", "E", "O"))
        assertEquals("かっかっ", typeCodes("k", "$", "k", "$"))
        assertEquals("かんきゅうこう", typeCodes("k", "<", "k", "Y", "k", "O"))
    }

    @Test
    fun palatalShortAndLongRimesHashCaretPipeYAndZ() {
        assertEquals("ゃゅょ", typeCodes("#", "^", "|"))
        assertEquals("きゃきゅきょ", typeCodes("k", "#", "k", "^", "k", "|"))
        assertEquals("しゃしゅしょ", typeCodes("s", "#", "s", "^", "s", "|"))
        assertEquals("じゃじゅじょ", typeCodes("z", "#", "z", "^", "z", "|"))
        assertEquals("ちゃちゅちょ", typeCodes("t", "#", "t", "^", "t", "|"))
        assertEquals("ぎゃぎゅぎょ", typeCodes("g", "#", "g", "^", "g", "|"))
        assertEquals("ひゃびゅぴょ", typeCodes("h", "#", "b", "^", "p", "|"))
        assertEquals("いう", typeCodes("Y"))
        assertEquals("よう", typeCodes("Z"))
        assertEquals("ひゅう", typeCodes("h", "Y"))
        assertEquals("びょう", typeCodes("b", "Z"))
        assertEquals("ぴょう", typeCodes("p", "Z"))
        assertEquals("みょう", typeCodes("m", "Z"))
        assertEquals("きょう", typeCodes("k", "Z"))
        assertEquals("しゅう", typeCodes("s", "Y"))
        assertEquals("しゅう", typeCodes("sh", "Y"))
        assertEquals("ちょう", typeCodes("t", "Z"))
        assertEquals("ちょう", typeCodes("ch", "Z"))
        assertEquals("じゅう", typeCodes("j", "Y"))
        assertEquals("りゅう", typeCodes("r", "Y"))
        assertEquals("にょう", typeCodes("n", "Z"))
    }

    @Test
    fun autoSokuonAutoNAndStandaloneQBackslash() {
        assertEquals("っか", typeCodes("k", "k", "a"))
        assertEquals("っしゃ", typeCodes("s", "sh", "a"))
        assertEquals("っちゃ", typeCodes("t", "ch", "a"))
        assertEquals("ん", typeCodes("n", "n"))
        assertEquals("んか", typeCodes("n", "k", "a"))
        assertEquals("にゃ", typeCodes("n", "y", "a"))
        assertEquals("っ", typeCodes("Q"))
        assertEquals("かん", typeCodes("k", "a", "\\"))
        assertEquals("あん", typeCodes("a", "n", "\\"))
        assertEquals("かん", GodanConverter.flush("かｎ"))
        assertEquals("かん。", GodanConverter.applyLiteral("かｎ", "。"))
    }

    @Test
    fun modifiersDakutenHandakutenSmallAndToggle() {
        assertEquals("が", typeCodes("k", "a", "\""))
        assertEquals("か", typeCodes("k", "a", "\"", "\""))
        assertEquals("ぱ", typeCodes("h", "a", "'"))
        assertEquals("は", typeCodes("h", "a", "'", "'"))
        assertEquals("ぁ", typeCodes("a", "`"))
        assertEquals("ゔ", typeCodes("u", "\""))
        assertEquals("う", typeCodes("u", "*", "*", "*"))
        assertEquals("ば", typeCodes("h", "a", "*"))
        assertEquals("ぱ", typeCodes("h", "a", "*", "*"))
        assertEquals("は", typeCodes("h", "a", "*", "*", "*"))
    }

    @Test
    fun layoutMatchesFinalizedSpecAndHasNoRow5DownFlicks() {
        val keys = GodanDefaultLayout.keys
        assertEquals(23, keys.size)
        val row4Keys = keys.filter { it.row == 4 }
        assertEquals(3, row4Keys.size)
        assertTrue(row4Keys.all { it.down == null })

        val r0c3 = keys.first { it.row == 0 && it.col == 3 }
        assertEquals(GodanSlotAction.Code("p"), r0c3.left?.action)
        assertEquals(GodanSlotAction.Code("f"), r0c3.up?.action)
        assertEquals(GodanSlotAction.Code("b"), r0c3.right?.action)

        val r1c3 = keys.first { it.row == 1 && it.col == 3 }
        assertEquals(GodanSlotAction.Literal("！"), r1c3.left?.action)
        assertEquals(GodanSlotAction.Literal("？"), r1c3.up?.action)
        assertEquals(GodanSlotAction.Literal("ー"), r1c3.right?.action)

        val r2c3 = keys.first { it.row == 2 && it.col == 3 }
        assertEquals(GodanSlotAction.Literal("〜"), r2c3.up?.action)

        val r3c2 = keys.first { it.row == 3 && it.col == 2 }
        assertEquals(GodanSlotAction.Literal("："), r3c2.left?.action)
        assertEquals(GodanSlotAction.Code("\\"), r3c2.up?.action)
        assertEquals(GodanSlotAction.Literal("・"), r3c2.right?.action)

        val r3c3 = keys.first { it.row == 3 && it.col == 3 }
        assertEquals(GodanSlotAction.Code("ry"), r3c3.up?.action)
        assertEquals(GodanSlotAction.Literal("…"), r3c3.right?.action)

        val r4c2 = keys.first { it.row == 4 && it.col == 2 }
        assertEquals(GodanSlotAction.Code("\""), r4c2.left?.action)
        assertEquals(GodanSlotAction.Code("'"), r4c2.up?.action)
        assertEquals(GodanSlotAction.Code("`"), r4c2.right?.action)
        assertNull(r4c2.down)

        val r4c3 = keys.first { it.row == 4 && it.col == 3 }
        assertEquals(GodanSlotAction.Literal("「"), r4c3.left?.action)
        assertEquals(GodanSlotAction.Code("v"), r4c3.up?.action)
        assertEquals(GodanSlotAction.Literal("」"), r4c3.right?.action)
        assertNull(r4c3.down)

        val r0c2 = keys.first { it.row == 0 && it.col == 2 }
        assertEquals(GodanSlotAction.Code("gy"), r0c2.left?.action)
        assertEquals(GodanSlotAction.Code("ky"), r0c2.up?.action)
        val r1c2 = keys.first { it.row == 1 && it.col == 2 }
        assertEquals(GodanSlotAction.Code("j"), r1c2.left?.action)
        assertEquals(GodanSlotAction.Code("sh"), r1c2.up?.action)
        val r2c2 = keys.first { it.row == 2 && it.col == 2 }
        assertEquals(GodanSlotAction.Code("Q"), r2c2.left?.action)
        assertEquals(GodanSlotAction.Code("ch"), r2c2.up?.action)
        assertEquals(GodanSlotAction.Code("Q"), keys.first { it.row == 2 && it.col == 2 }.left?.action)

        val r0c1 = keys.first { it.row == 0 && it.col == 1 }
        assertEquals(GodanSlotAction.Code("$"), r0c1.left?.action)
        assertEquals(GodanSlotAction.Code("A"), r0c1.right?.action)
        val r1c1 = keys.first { it.row == 1 && it.col == 1 }
        assertEquals(GodanSlotAction.Code("%"), r1c1.left?.action)
        assertEquals(GodanSlotAction.Code("Y"), r1c1.right?.action)
        val r2c1 = keys.first { it.row == 2 && it.col == 1 }
        assertEquals(GodanSlotAction.Code("&"), r2c1.left?.action)
        assertEquals(GodanSlotAction.Code("U"), r2c1.right?.action)
        val r3c1 = keys.first { it.row == 3 && it.col == 1 }
        assertEquals(GodanSlotAction.Code("="), r3c1.left?.action)
        assertEquals(GodanSlotAction.Code("E"), r3c1.right?.action)
        assertEquals(GodanSlotAction.Code("Z"), r3c1.down?.action)
        val r4c1 = keys.first { it.row == 4 && it.col == 1 }
        assertEquals(GodanSlotAction.Code("@"), r4c1.left?.action)
        assertEquals(GodanSlotAction.Code("O"), r4c1.right?.action)
    }

    @Test
    fun originalAndPlusLayoutsShareGridAndConvertDistinctCodes() {
        val plus = GodanDefaultLayout.keysFor(GodanLayoutStyle.PLUS)
        val original = GodanDefaultLayout.keysFor(GodanLayoutStyle.ORIGINAL)

        assertEquals(plus.size, original.size)
        plus.zip(original).forEach { (p, o) ->
            assertEquals(p.id, o.id)
            assertEquals(p.row, o.row)
            assertEquals(p.col, o.col)
            assertEquals(p.rowSpan, o.rowSpan)
            assertEquals(p.role, o.role)
        }

        assertEquals("あっ", typeCodes("$"))
        assertEquals("ぎゃ", typeCodes("gy", "a"))
        assertEquals("ぱ", typeCodes("h", "a", "'"))

        assertEquals("きゃ", typeCodes("k", "#"))
        assertEquals("きゅ", typeCodes("k", "^"))
        assertEquals("きょ", typeCodes("k", "|"))
        assertEquals("ゃぃゅぇょ", typeCodes("#", "+", "^", "_", "|"))
        assertEquals("ふぃ", typeCodes("f", "+"))
        assertEquals("しぇ", typeCodes("s", "_"))
        assertEquals("うぇ", typeCodes("w", "_"))

        val originalById = original.associateBy { it.id }
        assertEquals(GodanSlotAction.Code("#"), originalById.getValue("r0_c1_a").right?.action)
        assertEquals(GodanSlotAction.Code("+"), originalById.getValue("r1_c1_i").right?.action)
        assertEquals(GodanSlotAction.Code("^"), originalById.getValue("r2_c1_u").right?.action)
        assertEquals(GodanSlotAction.Code("_"), originalById.getValue("r3_c1_e").right?.action)
        assertEquals(null, originalById.getValue("r3_c1_e").down)
        assertEquals(GodanSlotAction.Code("|"), originalById.getValue("r4_c1_o").right?.action)

        assertEquals(null, originalById.getValue("r0_c2_k").left)
        assertEquals(GodanSlotAction.Code("q"), originalById.getValue("r0_c2_k").up?.action)
        assertEquals(GodanSlotAction.Code("p"), originalById.getValue("r0_c3_h").left?.action)
        assertEquals(GodanSlotAction.Code("f"), originalById.getValue("r0_c3_h").up?.action)
        assertEquals(null, originalById.getValue("r1_c2_s").left)
        assertEquals(GodanSlotAction.Code("j"), originalById.getValue("r1_c2_s").up?.action)
        assertEquals(GodanSlotAction.Literal("／"), originalById.getValue("r1_c3_m").left?.action)
        assertEquals(GodanSlotAction.Code("l"), originalById.getValue("r1_c3_m").up?.action)
        assertEquals(GodanSlotAction.Literal("ー"), originalById.getValue("r1_c3_m").right?.action)
        assertEquals(null, originalById.getValue("r2_c2_t").left)
        assertEquals(GodanSlotAction.Code("c"), originalById.getValue("r2_c2_t").up?.action)
        assertEquals(GodanSlotAction.Code("x"), originalById.getValue("r2_c3_y").up?.action)
        assertEquals(GodanSlotAction.Literal("："), originalById.getValue("r3_c2_n").left?.action)
        assertEquals(GodanSlotAction.Literal("・"), originalById.getValue("r3_c2_n").right?.action)
        assertEquals(GodanSlotAction.Literal("「"), originalById.getValue("r4_c3_w").left?.action)
        assertEquals(GodanSlotAction.Code("v"), originalById.getValue("r4_c3_w").up?.action)
        assertEquals(GodanSlotAction.Literal("」"), originalById.getValue("r4_c3_w").right?.action)

        assertEquals("!?#", originalById.getValue("r2_c0_sym").center.label)
        for (style in listOf(GodanLayoutStyle.PLUS, GodanLayoutStyle.ORIGINAL)) {
            val modKey = GodanDefaultLayout.keysFor(style).first { it.id == "r4_c2_globe_mod" }
            assertEquals(false, modKey.isDynamicGlobeMod)
            assertEquals("゛゜小", modKey.center.label)
            assertEquals(GodanSlotAction.Code("*"), modKey.center.action)
            assertEquals(GodanSlotAction.Code("\""), modKey.left?.action)
            assertEquals(GodanSlotAction.Code("'"), modKey.up?.action)
            assertEquals(GodanSlotAction.Code("`"), modKey.right?.action)
        }

        for (style in listOf(GodanLayoutStyle.PLUS, GodanLayoutStyle.ORIGINAL)) {
            val digits = GodanDefaultLayout.keysFor(style)
                .mapNotNull { (it.down?.action as? GodanSlotAction.Literal)?.text }
                .filter { it.length == 1 && it[0] in '０'..'９' }
                .joinToString("")
            assertEquals("１２３４５６７８９０", digits)
        }
    }
}
