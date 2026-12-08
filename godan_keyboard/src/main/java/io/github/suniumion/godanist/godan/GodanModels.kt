package io.github.suniumion.godanist.godan

enum class GodanLayoutStyle {
    PLUS,
    ORIGINAL,
}

enum class GodanDirection {
    CENTER,
    LEFT,
    UP,
    RIGHT,
    DOWN,
}

enum class GodanKeyRole {
    VOWEL,
    CONSONANT,
    MODIFIER,
    FUNCTION,
}

enum class GodanCommand {
    UNDO,
    BACKSPACE,
    CURSOR_LEFT,
    CURSOR_UP,
    CURSOR_RIGHT,
    CURSOR_DOWN,
    SYMBOL_LAYER,
    MODE_SWITCH,
    SPACE,
    ENTER,
    SHOW_IME_PICKER,
}

sealed interface GodanSlotAction {
    data class Code(val code: String) : GodanSlotAction
    data class Literal(val text: String) : GodanSlotAction
    data class Command(val command: GodanCommand) : GodanSlotAction
    data object DynamicGlobeOrModifier : GodanSlotAction
}

data class GodanSlot(
    val action: GodanSlotAction,
    val label: String,
    val popup: String,
)

data class GodanKeySpec(
    val id: String,
    val row: Int,
    val col: Int,
    val rowSpan: Int = 1,
    val role: GodanKeyRole,
    val center: GodanSlot,
    val left: GodanSlot? = null,
    val up: GodanSlot? = null,
    val right: GodanSlot? = null,
    val down: GodanSlot? = null,
    val isDynamicGlobeMod: Boolean = false,
) {
    fun slotFor(direction: GodanDirection): GodanSlot? = when (direction) {
        GodanDirection.CENTER -> center
        GodanDirection.LEFT -> left
        GodanDirection.UP -> up
        GodanDirection.RIGHT -> right
        GodanDirection.DOWN -> down
    }
}

object GodanDefaultLayout {
    const val ROWS = 5
    const val COLS = 5

    private fun code(value: String, label: String, popup: String = label) =
        GodanSlot(GodanSlotAction.Code(value), label, popup)

    private fun literal(value: String, label: String = value, popup: String = value) =
        GodanSlot(GodanSlotAction.Literal(value), label, popup)

    private fun cmd(command: GodanCommand, label: String, popup: String = label) =
        GodanSlot(GodanSlotAction.Command(command), label, popup)

    val keys: List<GodanKeySpec> = listOf(
        // Row 0
        GodanKeySpec(
            id = "r0_c0_undo",
            row = 0,
            col = 0,
            role = GodanKeyRole.FUNCTION,
            center = cmd(GodanCommand.UNDO, "↶"),
        ),
        GodanKeySpec(
            id = "r0_c1_a",
            row = 0,
            col = 1,
            role = GodanKeyRole.VOWEL,
            center = code("a", "A", "あ"),
            left = code("$", "", "あっ"),
            up = code("<", "", "あん"),
            right = code("A", "", "あい"),
            down = literal("１", "1", "１"),
        ),
        GodanKeySpec(
            id = "r0_c2_k",
            row = 0,
            col = 2,
            role = GodanKeyRole.CONSONANT,
            center = code("k", "K", "Ｋ"),
            left = code("gy", "GY", "ＧＹ"),
            up = code("ky", "KY", "ＫＹ"),
            right = code("g", "G", "Ｇ"),
            down = literal("２", "2", "２"),
        ),
        GodanKeySpec(
            id = "r0_c3_h",
            row = 0,
            col = 3,
            role = GodanKeyRole.CONSONANT,
            center = code("h", "H", "Ｈ"),
            left = code("p", "P", "Ｐ"),
            up = code("f", "F", "Ｆ"),
            right = code("b", "B", "Ｂ"),
            down = literal("３", "3", "３"),
        ),
        GodanKeySpec(
            id = "r0_c4_backspace",
            row = 0,
            col = 4,
            role = GodanKeyRole.FUNCTION,
            center = cmd(GodanCommand.BACKSPACE, "⌫"),
        ),

        // Row 1
        GodanKeySpec(
            id = "r1_c0_cursor_left",
            row = 1,
            col = 0,
            role = GodanKeyRole.FUNCTION,
            center = cmd(GodanCommand.CURSOR_LEFT, "◀"),
            left = cmd(GodanCommand.CURSOR_LEFT, "", "◀"),
            up = cmd(GodanCommand.CURSOR_UP, "", "↑"),
            right = cmd(GodanCommand.CURSOR_RIGHT, "", "▶"),
            down = cmd(GodanCommand.CURSOR_DOWN, "", "↓"),
        ),
        GodanKeySpec(
            id = "r1_c1_i",
            row = 1,
            col = 1,
            role = GodanKeyRole.VOWEL,
            center = code("i", "I", "い"),
            left = code("%", "", "いっ"),
            up = code(">", "", "いん"),
            right = code("Y", "", "ゅう"),
            down = literal("４", "4", "４"),
        ),
        GodanKeySpec(
            id = "r1_c2_s",
            row = 1,
            col = 2,
            role = GodanKeyRole.CONSONANT,
            center = code("s", "S", "Ｓ"),
            left = code("j", "J", "Ｊ"),
            up = code("sh", "SH", "ＳＨ"),
            right = code("z", "Z", "Ｚ"),
            down = literal("５", "5", "５"),
        ),
        GodanKeySpec(
            id = "r1_c3_m",
            row = 1,
            col = 3,
            role = GodanKeyRole.CONSONANT,
            center = code("m", "M", "Ｍ"),
            left = literal("／"),
            up = literal("："),
            right = literal("ー"),
            down = literal("６", "6", "６"),
        ),
        GodanKeySpec(
            id = "r1_c4_cursor_right",
            row = 1,
            col = 4,
            role = GodanKeyRole.FUNCTION,
            center = cmd(GodanCommand.CURSOR_RIGHT, "▶"),
            left = cmd(GodanCommand.CURSOR_LEFT, "", "◀"),
            up = cmd(GodanCommand.CURSOR_UP, "", "↑"),
            right = cmd(GodanCommand.CURSOR_RIGHT, "", "▶"),
            down = cmd(GodanCommand.CURSOR_DOWN, "", "↓"),
        ),

        // Row 2
        GodanKeySpec(
            id = "r2_c0_sym",
            row = 2,
            col = 0,
            role = GodanKeyRole.FUNCTION,
            center = cmd(GodanCommand.SYMBOL_LAYER, "!?#"),
        ),
        GodanKeySpec(
            id = "r2_c1_u",
            row = 2,
            col = 1,
            role = GodanKeyRole.VOWEL,
            center = code("u", "U", "う"),
            left = code("&", "", "うっ"),
            up = code("{", "", "うん"),
            right = code("U", "", "うう"),
            down = literal("７", "7", "７"),
        ),
        GodanKeySpec(
            id = "r2_c2_t",
            row = 2,
            col = 2,
            role = GodanKeyRole.CONSONANT,
            center = code("t", "T", "Ｔ"),
            left = code("Q", "っ", "っ"),
            up = code("ch", "CH", "ＣＨ"),
            right = code("d", "D", "Ｄ"),
            down = literal("８", "8", "８"),
        ),
        GodanKeySpec(
            id = "r2_c3_y",
            row = 2,
            col = 3,
            role = GodanKeyRole.CONSONANT,
            center = code("y", "Y", "Ｙ"),
            left = literal("（"),
            up = code("ry", "RY", "ＲＹ"),
            right = literal("）"),
            down = literal("９", "9", "９"),
        ),
        GodanKeySpec(
            id = "r2_c4_space",
            row = 2,
            col = 4,
            role = GodanKeyRole.FUNCTION,
            center = cmd(GodanCommand.SPACE, "␣"),
        ),

        // Row 3 (with left & right column spans into Row 4)
        GodanKeySpec(
            id = "r3_c0_mode_abc",
            row = 3,
            col = 0,
            rowSpan = 2,
            role = GodanKeyRole.FUNCTION,
            center = cmd(GodanCommand.MODE_SWITCH, "あa"),
        ),
        GodanKeySpec(
            id = "r3_c1_e",
            row = 3,
            col = 1,
            role = GodanKeyRole.VOWEL,
            center = code("e", "E", "え"),
            left = code("=", "", "えっ"),
            up = code("}", "", "えん"),
            right = code("E", "", "えい"),
            down = code("Z", "", "ょう"),
        ),
        GodanKeySpec(
            id = "r3_c2_n",
            row = 3,
            col = 2,
            role = GodanKeyRole.CONSONANT,
            center = code("n", "N", "Ｎ"),
            left = code("ny", "NY", "ＮＹ"),
            up = code("\\", "ん", "ん"),
            right = literal("・"),
            down = literal("０", "0", "０"),
        ),
        GodanKeySpec(
            id = "r3_c3_r",
            row = 3,
            col = 3,
            role = GodanKeyRole.CONSONANT,
            center = code("r", "R", "Ｒ"),
            left = literal("。"),
            up = literal("？"),
            right = literal("！"),
            down = literal("、"),
        ),
        GodanKeySpec(
            id = "r3_c4_enter",
            row = 3,
            col = 4,
            rowSpan = 2,
            role = GodanKeyRole.FUNCTION,
            center = cmd(GodanCommand.ENTER, "⏎"),
        ),

        // Row 4 (center 3 columns; zero down-flicks)
        GodanKeySpec(
            id = "r4_c1_o",
            row = 4,
            col = 1,
            role = GodanKeyRole.VOWEL,
            center = code("o", "O", "お"),
            left = code("@", "", "おっ"),
            up = code("~", "", "おん"),
            right = code("O", "", "おう"),
            down = null,
        ),
        GodanKeySpec(
            id = "r4_c2_globe_mod",
            row = 4,
            col = 2,
            role = GodanKeyRole.MODIFIER,
            center = GodanSlot(GodanSlotAction.DynamicGlobeOrModifier, "🌐/゛゜", "゛゜"),
            left = null,
            up = null,
            right = null,
            down = null,
            isDynamicGlobeMod = true,
        ),
        GodanKeySpec(
            id = "r4_c3_w",
            row = 4,
            col = 3,
            role = GodanKeyRole.CONSONANT,
            center = code("w", "W", "Ｗ"),
            left = literal("「"),
            up = code("v", "V", "Ｖ"),
            right = literal("」"),
            down = null,
        ),
    )

    private val originalOverrides: Map<String, (GodanKeySpec) -> GodanKeySpec> = mapOf(
        "r0_c1_a" to {
            it.copy(
                center = code("a", "A", "あ"),
                left = code("$", "っ", "あっ"),
                up = code("<", "ん", "あん"),
                right = code("A", "あい", "あい"),
                down = literal("１", "1", "１"),
            )
        },
        "r0_c2_k" to {
            it.copy(
                center = code("k", "K", "ｋ"),
                left = code("ky", "ky", "ｋｙ"),
                up = code("gy", "gy", "ｇｙ"),
                right = code("g", "g", "ｇ"),
                down = literal("２", "2", "２"),
            )
        },
        "r0_c3_h" to {
            it.copy(
                center = code("h", "H", "ｈ"),
                left = code("f", "f", "ｆ"),
                up = code("p", "p", "ｐ"),
                right = code("b", "b", "ｂ"),
                down = literal("３", "3", "３"),
            )
        },
        "r1_c1_i" to {
            it.copy(
                center = code("i", "I", "い"),
                left = code("%", "っ", "いっ"),
                up = code(">", "ん", "いん"),
                right = code("Y", "ゅう", "ゅう"),
                down = literal("４", "4", "４"),
            )
        },
        "r1_c2_s" to {
            it.copy(
                center = code("s", "S", "ｓ"),
                left = code("sh", "sh", "ｓｈ"),
                up = code("j", "j", "ｊ"),
                right = code("z", "z", "ｚ"),
                down = literal("５", "5", "５"),
            )
        },
        "r1_c3_m" to {
            it.copy(
                center = code("m", "M", "ｍ"),
                left = literal("「"),
                up = literal("："),
                right = literal("」"),
                down = literal("６", "6", "６"),
            )
        },
        "r2_c0_sym" to {
            it.copy(center = cmd(GodanCommand.SYMBOL_LAYER, "!?"))
        },
        "r2_c1_u" to {
            it.copy(
                center = code("u", "U", "う"),
                left = code("&", "っ", "うっ"),
                up = code("{", "ん", "うん"),
                right = code("U", "うう", "うう"),
                down = literal("７", "7", "７"),
            )
        },
        "r2_c2_t" to {
            it.copy(
                center = code("t", "T", "ｔ"),
                left = code("ch", "ch", "ｃｈ"),
                up = code("Q", "っ", "っ"),
                right = code("d", "d", "ｄ"),
                down = literal("８", "8", "８"),
            )
        },
        "r2_c3_y" to {
            it.copy(
                center = code("y", "Y", "ｙ"),
                left = literal("（"),
                up = code("ry", "ry", "ｒｙ"),
                right = literal("）"),
                down = literal("９", "9", "９"),
            )
        },
        "r3_c1_e" to {
            it.copy(
                center = code("e", "E", "え"),
                left = code("=", "っ", "えっ"),
                up = code("}", "ん", "えん"),
                right = code("E", "えい", "えい"),
                down = code("Z", "ょう", "ょう"),
            )
        },
        "r3_c2_n" to {
            it.copy(
                center = code("n", "N", "ｎ"),
                left = code("ny", "ny", "ｎｙ"),
                up = code("\\", "ん", "ん"),
                right = literal("ー"),
                down = literal("０", "0", "０"),
            )
        },
        "r3_c3_r" to {
            it.copy(
                center = code("r", "R", "ｒ"),
                left = literal("。"),
                up = literal("？"),
                right = literal("！"),
                down = literal("、"),
            )
        },
        "r4_c1_o" to {
            it.copy(
                center = code("o", "O", "お"),
                left = code("@", "っ", "おっ"),
                up = code("~", "ん", "おん"),
                right = code("O", "おう", "おう"),
                down = null,
            )
        },
        "r4_c2_globe_mod" to {
            it.copy(
                center = GodanSlot(GodanSlotAction.DynamicGlobeOrModifier, "🌐/゛゜", "゛゜"),
                left = code("'", "゜", "゜"),
                up = code("`", "小", "小"),
                right = code("\"", "゛", "゛"),
                down = null,
                isDynamicGlobeMod = true,
            )
        },
        "r4_c3_w" to {
            it.copy(
                center = code("w", "W", "ｗ"),
                left = literal("／"),
                up = literal("・"),
                right = code("v", "v", "ｖ"),
                down = null,
            )
        },
    )

    val originalKeys: List<GodanKeySpec> by lazy {
        keys.map { spec -> originalOverrides[spec.id]?.invoke(spec) ?: spec }
    }

    fun keysFor(style: GodanLayoutStyle): List<GodanKeySpec> = when (style) {
        GodanLayoutStyle.PLUS -> keys
        GodanLayoutStyle.ORIGINAL -> originalKeys
    }
}
