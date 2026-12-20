package io.github.suniumion.godanist.keyboard.flick

import android.graphics.Typeface
import io.github.suniumion.godanist.keyboard.godan.GodanDirection
import io.github.suniumion.godanist.theme.EnterAction
import io.github.suniumion.godanist.theme.GboardDefaultPalette

enum class FlickKeyboardMode {
    JAPANESE,
    ENGLISH,
}

enum class FlickCommand {
    UNDO,
    BACKSPACE,
    CURSOR_LEFT,
    CURSOR_RIGHT,
    CURSOR_UP,
    CURSOR_DOWN,
    SYMBOL_LAYER,
    MODE_SWITCH,
    SPACE,
    ENTER,
    KANA_MOD_CYCLE,
    KANA_MOD_DAKUTEN,
    KANA_MOD_HANDAKUTEN,
    KANA_MOD_SMALL,
    CASE_TOGGLE,
}

internal sealed interface FlickSlotAction {
    data class Literal(val text: String) : FlickSlotAction
    data class Cmd(val command: FlickCommand) : FlickSlotAction
}

internal data class FlickSlot(
    val label: String,
    val action: FlickSlotAction,
)

internal data class FlickKeySpec(
    val col: Int,
    val row: Int,
    val rowSpan: Int = 1,
    val isSpecial: Boolean = false,
    val isEnter: Boolean = false,
    val isSpace: Boolean = false,
    val isLetterGroup: Boolean = false,
    val subHint: String = "",
    val center: FlickSlot,
    val left: FlickSlot? = null,
    val up: FlickSlot? = null,
    val right: FlickSlot? = null,
    val down: FlickSlot? = null,
) {
    fun slotFor(dir: GodanDirection): FlickSlot? = when (dir) {
        GodanDirection.CENTER -> center
        GodanDirection.LEFT -> left
        GodanDirection.UP -> up
        GodanDirection.RIGHT -> right
        GodanDirection.DOWN -> down
    }
}

internal class FlickRenderState(
    var mode: FlickKeyboardMode = FlickKeyboardMode.JAPANESE,
    var shiftState: FlickKeyboardView.ShiftState = FlickKeyboardView.ShiftState.OFF,
    var palette: GboardDefaultPalette.Palette,
    var customTypeface: Typeface? = null,
    var showKeyBorders: Boolean = false,
    var showFlickGuide: Boolean = true,
    var useHalfWidthSpace: Boolean = false,
    var hasComposingText: Boolean = false,
    var hasReconvertSelection: Boolean = false,
    var enterAction: EnterAction = EnterAction.NEWLINE,
    var punctuationCommaText: String = "、",
    var punctuationPeriodText: String = "。",
)

internal object FlickLayoutCatalog {

    fun buildKeys(mode: FlickKeyboardMode): List<FlickKeySpec> =
        if (mode == FlickKeyboardMode.JAPANESE) buildJapaneseKeys() else buildEnglishKeys()

    private fun buildJapaneseKeys(): List<FlickKeySpec> = listOf(
        // Left column
        FlickKeySpec(
            col = 0, row = 0, isSpecial = true,
            center = FlickSlot("↶", FlickSlotAction.Cmd(FlickCommand.UNDO)),
        ),
        FlickKeySpec(
            col = 0, row = 1, isSpecial = true,
            center = FlickSlot("◀", FlickSlotAction.Cmd(FlickCommand.CURSOR_LEFT)),
            left = FlickSlot("◀", FlickSlotAction.Cmd(FlickCommand.CURSOR_LEFT)),
            up = FlickSlot("▲", FlickSlotAction.Cmd(FlickCommand.CURSOR_UP)),
            right = FlickSlot("▶", FlickSlotAction.Cmd(FlickCommand.CURSOR_RIGHT)),
            down = FlickSlot("▼", FlickSlotAction.Cmd(FlickCommand.CURSOR_DOWN)),
        ),
        FlickKeySpec(
            col = 0, row = 2, isSpecial = true,
            center = FlickSlot("!?#", FlickSlotAction.Cmd(FlickCommand.SYMBOL_LAYER)),
        ),
        FlickKeySpec(
            col = 0, row = 3, isSpecial = true,
            center = FlickSlot("あa", FlickSlotAction.Cmd(FlickCommand.MODE_SWITCH)),
        ),
        // Kana 3x4 grid
        kanaKey(1, 0, "あ", "い", "う", "え", "お"),
        kanaKey(2, 0, "か", "き", "く", "け", "こ"),
        kanaKey(3, 0, "さ", "し", "す", "せ", "そ"),
        kanaKey(1, 1, "た", "ち", "つ", "て", "と"),
        kanaKey(2, 1, "な", "に", "ぬ", "ね", "の"),
        kanaKey(3, 1, "は", "ひ", "ふ", "へ", "ほ"),
        kanaKey(1, 2, "ま", "み", "む", "め", "も"),
        kanaKey(2, 2, "や", "「", "ゆ", "」", "よ"),
        kanaKey(3, 2, "ら", "り", "る", "れ", "ろ"),
        FlickKeySpec(
            col = 1, row = 3, isSpecial = true,
            center = FlickSlot("゛゜小", FlickSlotAction.Cmd(FlickCommand.KANA_MOD_CYCLE)),
            left = FlickSlot("゛", FlickSlotAction.Cmd(FlickCommand.KANA_MOD_DAKUTEN)),
            up = FlickSlot("゜", FlickSlotAction.Cmd(FlickCommand.KANA_MOD_HANDAKUTEN)),
            right = FlickSlot("小", FlickSlotAction.Cmd(FlickCommand.KANA_MOD_SMALL)),
        ),
        kanaKey(2, 3, "わ", "を", "ん", "ー", "〜"),
        FlickKeySpec(
            col = 3, row = 3,
            center = FlickSlot("、", FlickSlotAction.Literal("、")),
            left = FlickSlot("。", FlickSlotAction.Literal("。")),
            up = FlickSlot("?", FlickSlotAction.Literal("?")),
            right = FlickSlot("!", FlickSlotAction.Literal("!")),
            down = FlickSlot("…", FlickSlotAction.Literal("…")),
            subHint = "。?!",
        ),
        // Right column
        FlickKeySpec(
            col = 4, row = 0, isSpecial = true,
            center = FlickSlot("⌫", FlickSlotAction.Cmd(FlickCommand.BACKSPACE)),
        ),
        FlickKeySpec(
            col = 4, row = 1, isSpecial = true,
            center = FlickSlot("▶", FlickSlotAction.Cmd(FlickCommand.CURSOR_RIGHT)),
            left = FlickSlot("◀", FlickSlotAction.Cmd(FlickCommand.CURSOR_LEFT)),
            up = FlickSlot("▲", FlickSlotAction.Cmd(FlickCommand.CURSOR_UP)),
            right = FlickSlot("▶", FlickSlotAction.Cmd(FlickCommand.CURSOR_RIGHT)),
            down = FlickSlot("▼", FlickSlotAction.Cmd(FlickCommand.CURSOR_DOWN)),
        ),
        FlickKeySpec(
            col = 4, row = 2, isSpecial = true, isSpace = true,
            center = FlickSlot("空白", FlickSlotAction.Cmd(FlickCommand.SPACE)),
        ),
        FlickKeySpec(
            col = 4, row = 3, isSpecial = true, isEnter = true,
            center = FlickSlot("Enter", FlickSlotAction.Cmd(FlickCommand.ENTER)),
        ),
    )

    private fun buildEnglishKeys(): List<FlickKeySpec> = listOf(
        // Left column
        FlickKeySpec(
            col = 0, row = 0, isSpecial = true,
            center = FlickSlot("◀", FlickSlotAction.Cmd(FlickCommand.CURSOR_LEFT)),
            left = FlickSlot("◀", FlickSlotAction.Cmd(FlickCommand.CURSOR_LEFT)),
            up = FlickSlot("▲", FlickSlotAction.Cmd(FlickCommand.CURSOR_UP)),
            right = FlickSlot("▶", FlickSlotAction.Cmd(FlickCommand.CURSOR_RIGHT)),
            down = FlickSlot("▼", FlickSlotAction.Cmd(FlickCommand.CURSOR_DOWN)),
        ),
        FlickKeySpec(
            col = 0, row = 1, isSpecial = true,
            center = FlickSlot("▶", FlickSlotAction.Cmd(FlickCommand.CURSOR_RIGHT)),
            left = FlickSlot("◀", FlickSlotAction.Cmd(FlickCommand.CURSOR_LEFT)),
            up = FlickSlot("▲", FlickSlotAction.Cmd(FlickCommand.CURSOR_UP)),
            right = FlickSlot("▶", FlickSlotAction.Cmd(FlickCommand.CURSOR_RIGHT)),
            down = FlickSlot("▼", FlickSlotAction.Cmd(FlickCommand.CURSOR_DOWN)),
        ),
        FlickKeySpec(
            col = 0, row = 2, isSpecial = true,
            center = FlickSlot("!?#", FlickSlotAction.Cmd(FlickCommand.SYMBOL_LAYER)),
        ),
        FlickKeySpec(
            col = 0, row = 3, isSpecial = true,
            center = FlickSlot("あa", FlickSlotAction.Cmd(FlickCommand.MODE_SWITCH)),
        ),
        // English 3x4 grid
        FlickKeySpec(
            col = 1, row = 0,
            center = FlickSlot("@", FlickSlotAction.Literal("@")),
            left = FlickSlot("#", FlickSlotAction.Literal("#")),
            up = FlickSlot("/", FlickSlotAction.Literal("/")),
            right = FlickSlot("&", FlickSlotAction.Literal("&")),
            down = FlickSlot("_", FlickSlotAction.Literal("_")),
            subHint = "#/",
        ),
        englishGroupKey(2, 0, "a", "b", "c", null),
        englishGroupKey(3, 0, "d", "e", "f", null),
        englishGroupKey(1, 1, "g", "h", "i", null),
        englishGroupKey(2, 1, "j", "k", "l", null),
        englishGroupKey(3, 1, "m", "n", "o", null),
        englishGroupKey(1, 2, "p", "q", "r", "s"),
        englishGroupKey(2, 2, "t", "u", "v", null),
        englishGroupKey(3, 2, "w", "x", "y", "z"),
        FlickKeySpec(
            col = 1, row = 3, isSpecial = true,
            center = FlickSlot("a/A", FlickSlotAction.Cmd(FlickCommand.CASE_TOGGLE)),
        ),
        FlickKeySpec(
            col = 2, row = 3,
            center = FlickSlot("'", FlickSlotAction.Literal("'")),
            left = FlickSlot("-", FlickSlotAction.Literal("-")),
            up = FlickSlot(".", FlickSlotAction.Literal(".")),
            right = FlickSlot(",", FlickSlotAction.Literal(",")),
            down = FlickSlot("/", FlickSlotAction.Literal("/")),
            subHint = "-.,",
        ),
        FlickKeySpec(
            col = 3, row = 3,
            center = FlickSlot("?", FlickSlotAction.Literal("?")),
            left = FlickSlot("!", FlickSlotAction.Literal("!")),
            up = FlickSlot(":", FlickSlotAction.Literal(":")),
            right = FlickSlot(";", FlickSlotAction.Literal(";")),
            down = FlickSlot("\"", FlickSlotAction.Literal("\"")),
            subHint = "!:",
        ),
        // Right column
        FlickKeySpec(
            col = 4, row = 0, isSpecial = true,
            center = FlickSlot("⌫", FlickSlotAction.Cmd(FlickCommand.BACKSPACE)),
        ),
        FlickKeySpec(
            col = 4, row = 1, isSpecial = true, isSpace = true,
            center = FlickSlot("Space", FlickSlotAction.Cmd(FlickCommand.SPACE)),
        ),
        FlickKeySpec(
            col = 4, row = 2, rowSpan = 2, isSpecial = true, isEnter = true,
            center = FlickSlot("Enter", FlickSlotAction.Cmd(FlickCommand.ENTER)),
        ),
    )

    private fun kanaKey(
        col: Int,
        row: Int,
        c: String,
        l: String,
        u: String,
        r: String,
        d: String,
    ): FlickKeySpec = FlickKeySpec(
        col = col,
        row = row,
        center = FlickSlot(c, FlickSlotAction.Literal(c)),
        left = FlickSlot(l, FlickSlotAction.Literal(l)),
        up = FlickSlot(u, FlickSlotAction.Literal(u)),
        right = FlickSlot(r, FlickSlotAction.Literal(r)),
        down = FlickSlot(d, FlickSlotAction.Literal(d)),
    )

    private fun englishGroupKey(
        col: Int,
        row: Int,
        c: String,
        l: String,
        u: String,
        r: String?,
    ): FlickKeySpec = FlickKeySpec(
        col = col,
        row = row,
        isLetterGroup = true,
        subHint = if (r != null) "$c$l$u$r" else "$c$l$u",
        center = FlickSlot(c, FlickSlotAction.Literal(c)),
        left = FlickSlot(l, FlickSlotAction.Literal(l)),
        up = FlickSlot(u, FlickSlotAction.Literal(u)),
        right = r?.let { FlickSlot(it, FlickSlotAction.Literal(it)) },
    )
}
