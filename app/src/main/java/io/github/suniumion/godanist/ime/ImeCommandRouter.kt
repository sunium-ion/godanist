package io.github.suniumion.godanist.ime

import android.content.Context
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import io.github.suniumion.godanist.clipboard.ClipboardHistoryStore
import io.github.suniumion.godanist.keyboard.godan.GodanCommand
import io.github.suniumion.godanist.keyboard.editing.TextEditingCommand
import io.github.suniumion.godanist.keyboard.flick.FlickCommand
import io.github.suniumion.godanist.keyboard.number.NumberCommand
import io.github.suniumion.godanist.keyboard.qwerty.QwertyCommand
import io.github.suniumion.godanist.keyboard.symbol.SymbolCommand
import io.github.suniumion.godanist.mozc.MozcSessionManager
import io.github.suniumion.godanist.mozc.MozcUiSnapshot
import org.mozc.android.inputmethod.japanese.protobuf.ProtoCommands.KeyEvent.SpecialKey

internal interface ImeCommandHost {
    val context: Context
    val mozc: MozcSessionManager
    val editorSync: ImeEditorSync
    val selectionController: ImeTextSelectionController
    val layerController: ImeLayerController
    val clipboardStore: ClipboardHistoryStore

    fun activeInputConnection(): InputConnection?
    fun activeEditorInfo(): EditorInfo?
    fun dispatchActiveKeyEvent(keyCode: Int)
    fun currentSpaceText(): String
    fun precedingTextIfStartingComposition(): String
    fun precedingTextBeforePreedit(): String
    fun commitLiteralText(text: String, resetHistoryChain: Boolean = true)
    fun replacePrecedingCharsAndCommit(deleteLength: Int, text: String, resetHistoryChain: Boolean = true)
    fun performEditorBackspace()
    fun performEditorEnter()
    fun moveEditorCursor(delta: Int)
    fun moveEditorCursorVertical(deltaY: Int)
    fun moveRoutedClipboardVertical(deltaY: Int, extendSelection: Boolean): Boolean
    fun finishAndResetComposition()
    fun resetSelectionState()
    fun syncLayerWithLanguageMode()
    fun updateActiveLayerViews()
    fun toggleLanguageMode()
    fun showInputMethodPicker()
    fun recordCompletedEnglishWordIfAllowed()
    fun updateEnglishPredictions()
    fun clearCandidates()
    fun cycleFlickShift()
    fun syncTextEditingSelectionActive()
    fun canReconvertCurrentSelection(): Boolean
    fun performReconvert()
}

internal class ImeCommandRouter(private val host: ImeCommandHost) {

    var lastActionWasEnglish12KeyChar: Boolean = false

    fun handleGodanCommand(cmd: GodanCommand) {
        when (cmd) {
            GodanCommand.UNDO -> host.mozc.sendUndo()
            GodanCommand.BACKSPACE -> dispatchBackspace(routeToMozcWhenComposing = true)
            GodanCommand.CURSOR_LEFT -> dispatchCursorHorizontal(-1, routeToMozcWhenComposing = true)
            GodanCommand.CURSOR_RIGHT -> dispatchCursorHorizontal(+1, routeToMozcWhenComposing = true)
            GodanCommand.CURSOR_UP -> dispatchCursorVertical(-1, blockWhenComposing = true)
            GodanCommand.CURSOR_DOWN -> dispatchCursorVertical(+1, blockWhenComposing = true)
            GodanCommand.SYMBOL_LAYER -> openSymbolLayer()
            GodanCommand.MODE_SWITCH -> host.toggleLanguageMode()
            GodanCommand.SPACE -> dispatchSpace(routeToMozcWhenComposing = true)
            GodanCommand.ENTER -> dispatchEnter(routeToMozcWhenComposing = true)
            GodanCommand.SHOW_IME_PICKER -> host.showInputMethodPicker()
        }
    }

    fun handleQwertyCommand(cmd: QwertyCommand) {
        val layer = host.layerController.activeLayer
        val isRomaji = layer == ActiveLayer.QWERTY_ROMAJI
        when (cmd) {
            QwertyCommand.BACKSPACE -> dispatchBackspace(routeToMozcWhenComposing = isRomaji)
            QwertyCommand.ENTER -> dispatchEnter(routeToMozcWhenComposing = isRomaji)
            QwertyCommand.SPACE -> dispatchSpace(
                routeToMozcWhenComposing = isRomaji,
                recordEnglishWord = layer == ActiveLayer.QWERTY_EN,
            )
            QwertyCommand.SYMBOL_LAYER -> openSymbolLayer()
            QwertyCommand.MODE_SWITCH -> host.toggleLanguageMode()
            QwertyCommand.SHOW_IME_PICKER -> host.showInputMethodPicker()
            QwertyCommand.CURSOR_LEFT -> dispatchCursorHorizontal(-1, routeToMozcWhenComposing = isRomaji)
            QwertyCommand.CURSOR_RIGHT -> dispatchCursorHorizontal(+1, routeToMozcWhenComposing = isRomaji)
            QwertyCommand.CURSOR_UP -> dispatchCursorVertical(-1, blockWhenComposing = isRomaji)
            QwertyCommand.CURSOR_DOWN -> dispatchCursorVertical(+1, blockWhenComposing = isRomaji)
            QwertyCommand.SHIFT -> Unit
        }
    }

    fun handleFlickCommand(cmd: FlickCommand) {
        if (cmd != FlickCommand.CASE_TOGGLE) {
            lastActionWasEnglish12KeyChar = false
        }
        val layer = host.layerController.activeLayer
        val isJpFlick = layer == ActiveLayer.FLICK_JP
        when (cmd) {
            FlickCommand.UNDO -> host.mozc.sendUndo()
            FlickCommand.BACKSPACE -> dispatchBackspace(routeToMozcWhenComposing = isJpFlick)
            FlickCommand.CURSOR_LEFT -> dispatchCursorHorizontal(-1, routeToMozcWhenComposing = isJpFlick)
            FlickCommand.CURSOR_RIGHT -> dispatchCursorHorizontal(+1, routeToMozcWhenComposing = isJpFlick)
            FlickCommand.CURSOR_UP -> dispatchCursorVertical(-1, blockWhenComposing = isJpFlick)
            FlickCommand.CURSOR_DOWN -> dispatchCursorVertical(+1, blockWhenComposing = isJpFlick)
            FlickCommand.SYMBOL_LAYER -> openSymbolLayer()
            FlickCommand.MODE_SWITCH -> host.toggleLanguageMode()
            FlickCommand.SPACE -> {
                val wasReconvert = !host.editorSync.hasPreeditInEditor && host.canReconvertCurrentSelection()
                dispatchSpace(
                    routeToMozcWhenComposing = isJpFlick,
                    recordEnglishWord = layer == ActiveLayer.FLICK_EN,
                )
                if (!wasReconvert && !host.editorSync.hasPreeditInEditor && layer == ActiveLayer.FLICK_EN) {
                    host.clearCandidates()
                }
            }
            FlickCommand.ENTER -> dispatchEnter(routeToMozcWhenComposing = isJpFlick)
            FlickCommand.KANA_MOD_CYCLE -> applyKanaModifier(KanaModifierKind.CYCLE)
            FlickCommand.KANA_MOD_DAKUTEN -> applyKanaModifier(KanaModifierKind.DAKUTEN)
            FlickCommand.KANA_MOD_HANDAKUTEN -> applyKanaModifier(KanaModifierKind.HANDAKUTEN)
            FlickCommand.KANA_MOD_SMALL -> applyKanaModifier(KanaModifierKind.SMALL)
            FlickCommand.CASE_TOGGLE -> handleFlickCaseToggle()
        }
    }

    fun handleNumberCommand(cmd: NumberCommand) {
        when (cmd) {
            NumberCommand.BACKSPACE -> host.performEditorBackspace()
            NumberCommand.SPACE -> host.commitLiteralText(" ")
            NumberCommand.ENTER -> host.performEditorEnter()
            NumberCommand.SWITCH_TO_TEXT -> host.syncLayerWithLanguageMode()
        }
    }

    fun handleSymbolCommand(cmd: SymbolCommand) {
        when (cmd) {
            SymbolCommand.BACK_TO_PREVIOUS -> {
                host.layerController.closeSymbols()
                host.updateActiveLayerViews()
            }
            SymbolCommand.BACKSPACE -> dispatchBackspace(routeToMozcWhenComposing = host.layerController.isJapaneseMode)
            SymbolCommand.SPACE -> dispatchSpace(routeToMozcWhenComposing = host.layerController.isJapaneseMode)
            SymbolCommand.ENTER -> dispatchEnter(routeToMozcWhenComposing = host.layerController.isJapaneseMode)
            SymbolCommand.TOGGLE_PAGE -> Unit
        }
    }

    fun handleTextEditingCommand(cmd: TextEditingCommand) {
        val ic = host.activeInputConnection() ?: return
        val sc = host.selectionController
        when (cmd) {
            TextEditingCommand.CURSOR_LEFT -> sc.moveHorizontal(ic, -1, host::dispatchActiveKeyEvent)
            TextEditingCommand.CURSOR_RIGHT -> sc.moveHorizontal(ic, +1, host::dispatchActiveKeyEvent)
            TextEditingCommand.CURSOR_UP -> sc.moveVertical(
                ic,
                host.activeEditorInfo(),
                -1,
                host::dispatchActiveKeyEvent,
                host::moveRoutedClipboardVertical,
            )
            TextEditingCommand.CURSOR_DOWN -> sc.moveVertical(
                ic,
                host.activeEditorInfo(),
                +1,
                host::dispatchActiveKeyEvent,
                host::moveRoutedClipboardVertical,
            )
            TextEditingCommand.LINE_START -> sc.moveToBoundary(ic, toEnd = false)
            TextEditingCommand.LINE_END -> sc.moveToBoundary(ic, toEnd = true)
            TextEditingCommand.TOGGLE_SELECT -> sc.toggleSelection(ic)
            TextEditingCommand.SELECT_ALL -> sc.selectAll(ic)
            TextEditingCommand.CUT -> {
                sc.cut(host.context, ic, host.editorSync)
                host.clipboardStore.syncFromSystemClipboard()
            }
            TextEditingCommand.COPY -> {
                sc.copy(host.context, ic)
                host.clipboardStore.syncFromSystemClipboard()
            }
            TextEditingCommand.PASTE -> sc.paste(host.context, ic, host.editorSync)
            TextEditingCommand.UNDO -> sc.undo(ic)
            TextEditingCommand.RECONVERT -> {
                host.performReconvert()
                return
            }
        }
        host.syncTextEditingSelectionActive()
    }

    private fun handleFlickCaseToggle() {
        val ic = host.activeInputConnection()
        val prev = if (lastActionWasEnglish12KeyChar) {
            ic?.getTextBeforeCursor(1, 0)?.toString()?.firstOrNull()
        } else {
            null
        }
        if (prev != null && (prev in 'a'..'z' || prev in 'A'..'Z')) {
            val toggled = if (prev.isLowerCase()) prev.uppercaseChar() else prev.lowercaseChar()
            host.replacePrecedingCharsAndCommit(1, toggled.toString())
            host.updateEnglishPredictions()
        } else {
            host.cycleFlickShift()
        }
    }

    private fun openSymbolLayer() {
        host.finishAndResetComposition()
        host.resetSelectionState()
        host.layerController.openSymbols()
        host.updateActiveLayerViews()
    }

    private fun dispatchBackspace(routeToMozcWhenComposing: Boolean) {
        if (routeToMozcWhenComposing && host.editorSync.hasPreeditInEditor) {
            host.mozc.sendSpecialKey(SpecialKey.BACKSPACE, MozcUiSnapshot.FallbackAction.BACKSPACE)
        } else {
            host.performEditorBackspace()
        }
    }

    private fun dispatchEnter(routeToMozcWhenComposing: Boolean) {
        if (routeToMozcWhenComposing && host.editorSync.hasPreeditInEditor) {
            host.mozc.sendSpecialKey(SpecialKey.ENTER, MozcUiSnapshot.FallbackAction.ENTER)
        } else {
            host.performEditorEnter()
        }
    }

    private fun dispatchSpace(routeToMozcWhenComposing: Boolean, recordEnglishWord: Boolean = false) {
        if (routeToMozcWhenComposing && host.editorSync.hasPreeditInEditor) {
            host.mozc.sendSpecialKey(SpecialKey.SPACE, MozcUiSnapshot.FallbackAction.SPACE)
        } else if (host.canReconvertCurrentSelection()) {
            host.performReconvert()
        } else {
            if (recordEnglishWord) {
                host.recordCompletedEnglishWordIfAllowed()
            }
            host.commitLiteralText(host.currentSpaceText())
        }
    }

    private fun dispatchCursorHorizontal(delta: Int, routeToMozcWhenComposing: Boolean) {
        if (routeToMozcWhenComposing && host.editorSync.hasPreeditInEditor) {
            if (delta < 0) {
                host.mozc.sendSpecialKey(SpecialKey.VIRTUAL_LEFT, MozcUiSnapshot.FallbackAction.CURSOR_LEFT)
            } else {
                host.mozc.sendSpecialKey(SpecialKey.VIRTUAL_RIGHT, MozcUiSnapshot.FallbackAction.CURSOR_RIGHT)
            }
        } else {
            host.moveEditorCursor(delta)
        }
    }

    private fun dispatchCursorVertical(deltaY: Int, blockWhenComposing: Boolean) {
        if (!(blockWhenComposing && host.editorSync.hasPreeditInEditor)) {
            host.moveEditorCursorVertical(deltaY)
        }
    }

    fun applyKanaModifier(kind: KanaModifierKind) {
        val ic = host.activeInputConnection() ?: return
        if (!host.editorSync.hasPreeditInEditor && !ic.getSelectedText(0).isNullOrEmpty()) return
        val lastChar = ic.getTextBeforeCursor(1, 0)?.toString()?.firstOrNull() ?: return
        val nextChar = KanaCharacterTransformer.transform(lastChar, kind) ?: return
        if (nextChar == lastChar) return
        if (host.editorSync.hasPreeditInEditor) {
            host.mozc.replaceLastPreeditChar(
                expectedLastChar = lastChar,
                replacementChar = nextChar,
                precedingBeforePreedit = host.precedingTextBeforePreedit(),
            )
        } else {
            host.replacePrecedingCharsAndCommit(1, nextChar.toString())
        }
    }
}
