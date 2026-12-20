package io.github.suniumion.godanist.keyboard.qwerty

import android.graphics.Typeface
import io.github.suniumion.godanist.theme.EnterAction
import io.github.suniumion.godanist.theme.GboardDefaultPalette

enum class QwertyMode {
    ENGLISH,
    ROMAJI_JAPANESE,
}

enum class QwertyCommand {
    BACKSPACE,
    ENTER,
    SPACE,
    SHIFT,
    SYMBOL_LAYER,
    MODE_SWITCH,
    SHOW_IME_PICKER,
    CURSOR_LEFT,
    CURSOR_RIGHT,
    CURSOR_UP,
    CURSOR_DOWN,
}

internal enum class QwertyShiftState { OFF, ONCE, CAPS }

internal sealed interface QwertyKeyAction {
    data class CharKey(
        val lower: Char,
        val upper: Char = lower.uppercaseChar(),
        val altUp: Char? = null,
    ) : QwertyKeyAction

    data class CmdKey(val command: QwertyCommand) : QwertyKeyAction
}

internal data class QwertyKeySpec(
    val action: QwertyKeyAction,
    val label: String,
    val weight: Float = 1f,
    val isSpecial: Boolean = false,
    val isEnter: Boolean = false,
    val isSpace: Boolean = false,
)

internal class QwertyRenderState(
    var mode: QwertyMode = QwertyMode.ENGLISH,
    var shiftState: QwertyShiftState = QwertyShiftState.OFF,
    var palette: GboardDefaultPalette.Palette,
    var customTypeface: Typeface? = null,
    var showKeyBorders: Boolean = true,
    var hasComposingText: Boolean = false,
    var hasReconvertSelection: Boolean = false,
    var enterAction: EnterAction = EnterAction.NEWLINE,
    var punctuationCommaText: String = "、",
    var punctuationPeriodText: String = "。",
)

internal object QwertyLayoutCatalog {

    fun buildRows(mode: QwertyMode, showNumberRow: Boolean): List<List<QwertyKeySpec>> {
        val newRows = mutableListOf<List<QwertyKeySpec>>()
        if (showNumberRow) {
            newRows.add(
                "1234567890".map { ch ->
                    QwertyKeySpec(QwertyKeyAction.CharKey(ch, ch), ch.toString())
                },
            )
        }
        val topRow = "qwertyuiop"
        val topDigits = "1234567890"
        newRows.add(
            topRow.mapIndexed { idx, ch ->
                QwertyKeySpec(
                    QwertyKeyAction.CharKey(
                        ch,
                        ch.uppercaseChar(),
                        altUp = if (!showNumberRow) topDigits[idx] else null,
                    ),
                    ch.toString(),
                )
            },
        )
        val midRow = "asdfghjkl"
        val midSymbols = "@*+-=/#()"
        newRows.add(
            buildList {
                midRow.forEachIndexed { idx, ch ->
                    add(
                        QwertyKeySpec(
                            QwertyKeyAction.CharKey(ch, altUp = midSymbols[idx]),
                            ch.toString(),
                        ),
                    )
                }
                if (mode == QwertyMode.ROMAJI_JAPANESE) {
                    add(QwertyKeySpec(QwertyKeyAction.CharKey('-', '-'), "ー"))
                }
            },
        )
        val botRow = "zxcvbnm"
        val botSymbols = "':\"?!~…"
        newRows.add(
            buildList {
                add(QwertyKeySpec(QwertyKeyAction.CmdKey(QwertyCommand.SHIFT), "", weight = 1.48f, isSpecial = true))
                botRow.forEachIndexed { idx, ch ->
                    add(
                        QwertyKeySpec(
                            QwertyKeyAction.CharKey(ch, altUp = botSymbols[idx]),
                            ch.toString(),
                        ),
                    )
                }
                add(QwertyKeySpec(QwertyKeyAction.CmdKey(QwertyCommand.BACKSPACE), "", weight = 1.48f, isSpecial = true))
            },
        )
        newRows.add(
            buildList {
                add(
                    QwertyKeySpec(
                        QwertyKeyAction.CmdKey(QwertyCommand.MODE_SWITCH),
                        "あa",
                        weight = 1.35f,
                        isSpecial = true,
                    ),
                )
                add(QwertyKeySpec(QwertyKeyAction.CmdKey(QwertyCommand.SYMBOL_LAYER), "!?#", weight = 1.15f, isSpecial = true))
                add(
                    if (mode == QwertyMode.ROMAJI_JAPANESE) {
                        QwertyKeySpec(QwertyKeyAction.CharKey(',', ','), "、", weight = 0.85f)
                    } else {
                        QwertyKeySpec(QwertyKeyAction.CharKey(',', ','), ",", weight = 0.85f)
                    },
                )
                add(QwertyKeySpec(QwertyKeyAction.CmdKey(QwertyCommand.SPACE), "", weight = 2.15f, isSpace = true))
                add(
                    if (mode == QwertyMode.ROMAJI_JAPANESE) {
                        QwertyKeySpec(QwertyKeyAction.CharKey('.', '.'), "。", weight = 0.85f)
                    } else {
                        QwertyKeySpec(QwertyKeyAction.CharKey('.', '.'), ".", weight = 0.85f)
                    },
                )
                add(QwertyKeySpec(QwertyKeyAction.CmdKey(QwertyCommand.CURSOR_LEFT), "", weight = 0.95f, isSpecial = true))
                add(QwertyKeySpec(QwertyKeyAction.CmdKey(QwertyCommand.CURSOR_RIGHT), "", weight = 0.95f, isSpecial = true))
                add(QwertyKeySpec(QwertyKeyAction.CmdKey(QwertyCommand.ENTER), "", weight = 1.75f, isSpecial = true, isEnter = true))
            },
        )
        return newRows
    }

    fun displayLabel(
        spec: QwertyKeySpec,
        mode: QwertyMode,
        shiftState: QwertyShiftState,
        punctuationCommaText: String = "、",
        punctuationPeriodText: String = "。",
    ): String {
        val action = spec.action
        if (action is QwertyKeyAction.CharKey) {
            if (mode == QwertyMode.ROMAJI_JAPANESE) {
                if (action.lower == ',') return punctuationCommaText
                if (action.lower == '.') return punctuationPeriodText
            }
            if (shiftState != QwertyShiftState.OFF ||
                (mode == QwertyMode.ROMAJI_JAPANESE && action.lower != action.upper)
            ) {
                return action.upper.toString()
            }
        }
        return spec.label
    }
}
