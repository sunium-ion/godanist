package io.github.suniumion.godanist.ime

import android.content.Context
import android.content.res.Configuration
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.core.view.isVisible
import io.github.suniumion.godanist.clipboard.ClipboardEditPopupView
import io.github.suniumion.godanist.clipboard.ClipboardHistoryStore
import io.github.suniumion.godanist.clipboard.ClipboardKeyboardView
import io.github.suniumion.godanist.keyboard.common.KeyboardAppearanceTarget
import io.github.suniumion.godanist.keyboard.editing.TextEditingKeyboardView
import io.github.suniumion.godanist.keyboard.flick.FlickKeyboardView
import io.github.suniumion.godanist.keyboard.godan.GodanKeyboardView
import io.github.suniumion.godanist.keyboard.number.NumberKeyboardView
import io.github.suniumion.godanist.keyboard.qwerty.QwertyKeyboardView
import io.github.suniumion.godanist.keyboard.symbol.SymbolKeyboardView
import io.github.suniumion.godanist.settings.ClipboardRetention
import io.github.suniumion.godanist.settings.OneHandedMode
import io.github.suniumion.godanist.settings.PreferencesRepository
import io.github.suniumion.godanist.theme.GboardDefaultPalette
import io.github.suniumion.godanist.theme.KeyboardFontResolver
import io.github.suniumion.godanist.theme.ThemePaletteResolver
import io.github.suniumion.godanist.ui.CandidateBarView
import io.github.suniumion.godanist.ui.dp
import kotlin.math.roundToInt

internal class ImeAppearanceTargets(
    val rootContainer: LinearLayout,
    val keyboardAreaFrame: FrameLayout,
    val imeShell: LinearLayout,
    val scaledImeContainer: ScaledImeContainer,
    val oneHandedSidePanel: OneHandedSidePanelView,
    val clipboardEditPopup: ClipboardEditPopupView,
    val candidateBar: CandidateBarView,
    val keyboardContainer: FrameLayout,
    val godanView: GodanKeyboardView,
    val flickView: FlickKeyboardView,
    val qwertyView: QwertyKeyboardView,
    val symbolView: SymbolKeyboardView,
    val clipboardView: ClipboardKeyboardView,
    val textEditingView: TextEditingKeyboardView,
    val numberView: NumberKeyboardView,
) {
    val keyboardViews: List<KeyboardAppearanceTarget> = listOf(
        godanView,
        flickView,
        qwertyView,
        symbolView,
        clipboardView,
        textEditingView,
        numberView,
    )
}

internal class ImeAppearanceController {

    fun resolvePalette(context: Context, prefs: PreferencesRepository): GboardDefaultPalette.Palette =
        ThemePaletteResolver.resolve(context, prefs.themeMode)

    fun applyAllPreferences(
        context: Context,
        targets: ImeAppearanceTargets,
        prefs: PreferencesRepository,
        clipboardStore: ClipboardHistoryStore,
        layerController: ImeLayerController,
        isEffectiveIncognito: Boolean,
        isTemporaryIncognito: Boolean,
        isInputViewActive: Boolean,
    ) {
        val palette = resolvePalette(context, prefs)
        val font = KeyboardFontResolver.resolve(context, prefs.keyboardFont)

        targets.rootContainer.background = null
        targets.keyboardAreaFrame.setBackgroundColor(palette.background)
        targets.imeShell.setBackgroundColor(palette.background)

        targets.clipboardEditPopup.setPalette(palette)
        targets.clipboardEditPopup.setKeyboardFont(font)

        targets.candidateBar.setPalette(palette)
        targets.candidateBar.setKeyboardFont(font)
        targets.candidateBar.setOneHandedActive(prefs.oneHandedMode != OneHandedMode.OFF)
        targets.candidateBar.setIncognitoActive(isTemporaryIncognito)
        targets.candidateBar.setTwoRowMode(prefs.twoRowCandidates)

        val punct = prefs.punctuationStyle
        val symbolSlash = prefs.symbolSlashStyle
        val showBorders = prefs.showKeyBorders

        for (target in targets.keyboardViews) {
            target.setPalette(palette)
            target.setKeyboardFont(font)
            target.showKeyBorders = showBorders
        }

        targets.godanView.layoutStyle = prefs.godanLayoutStyle
        targets.godanView.showPopup = prefs.showPopup
        targets.godanView.showDirectionalHints = prefs.showFlickGuide
        targets.godanView.useHalfWidthSpace = prefs.useHalfWidthSpace
        targets.godanView.flickSensitivityValue = prefs.flickSensitivity
        targets.godanView.punctuationCommaText = punct.commaText
        targets.godanView.punctuationPeriodText = punct.periodText
        targets.godanView.symbolSlashText = symbolSlash.symbolText

        targets.flickView.showPopup = prefs.showPopup
        targets.flickView.showFlickGuide = prefs.showFlickGuide
        targets.flickView.useHalfWidthSpace = prefs.useHalfWidthSpace
        targets.flickView.flickSensitivityValue = prefs.flickSensitivity
        targets.flickView.punctuationCommaText = punct.commaText
        targets.flickView.punctuationPeriodText = punct.periodText

        targets.qwertyView.showPopup = prefs.showPopup
        targets.qwertyView.showNumberRow = prefs.showQwertyNumberRow
        targets.qwertyView.flickSensitivityValue = prefs.flickSensitivity
        targets.qwertyView.punctuationCommaText = punct.commaText
        targets.qwertyView.punctuationPeriodText = punct.periodText

        targets.symbolView.recordHistory = prefs.learningEnabled && !isEffectiveIncognito

        val clipboardEnabled = prefs.clipboardRetention != ClipboardRetention.OFF
        prefs.clipboardRetention.applyTo(clipboardStore)
        if (ImeEditorController.shouldObserveClipboard(prefs.clipboardRetention, isEffectiveIncognito, isInputViewActive)) {
            clipboardStore.recordingEnabled = true
            clipboardStore.pruneExpired()
            clipboardStore.startObserving()
        } else {
            clipboardStore.recordingEnabled = false
            clipboardStore.stopObserving()
            if (!clipboardEnabled) {
                clipboardStore.clearUnpinned()
            } else {
                clipboardStore.pruneExpired()
            }
        }
        targets.clipboardView.historyRecordingEnabled = clipboardEnabled

        val oneHanded = prefs.oneHandedMode
        val widthPx = targets.keyboardAreaFrame.width.takeIf { it > 0 }
            ?: targets.rootContainer.width.takeIf { it > 0 }
            ?: context.resources.displayMetrics.widthPixels
        val metrics = computeOneHandedMetrics(
            containerWidthPx = widthPx,
            mode = oneHanded,
            scalePercent = prefs.oneHandedScale,
            minEmptyWidthPx = context.dp(40),
            minShellWidthPx = context.dp(180),
        )
        val shellLp = targets.scaledImeContainer.layoutParams as FrameLayout.LayoutParams
        shellLp.width = metrics.shellWidthPx
        shellLp.gravity = if (oneHanded == OneHandedMode.OFF) {
            Gravity.BOTTOM
        } else {
            Gravity.BOTTOM or if (oneHanded == OneHandedMode.LEFT) Gravity.START else Gravity.END
        }
        targets.scaledImeContainer.unscaledWidthPx = metrics.unscaledWidthPx
        targets.scaledImeContainer.contentScale = metrics.contentScale
        targets.scaledImeContainer.layoutParams = shellLp
        targets.oneHandedSidePanel.bind(
            mode = oneHanded,
            emptyWidthPx = metrics.emptyWidthPx,
            scalePercent = prefs.oneHandedScale,
            toolbarIconColor = palette.toolbarIcon,
        )
        updateHeightsForExpansion(context, targets, prefs, layerController, targets.candidateBar.isExpanded)
    }

    fun updateHeightsForExpansion(
        context: Context,
        targets: ImeAppearanceTargets,
        prefs: PreferencesRepository,
        layerController: ImeLayerController,
        expanded: Boolean,
    ) {
        val kbdHeight = keyboardHeightPx(context, prefs)
        val barLp = targets.candidateBar.layoutParams as LinearLayout.LayoutParams
        val kbdLp = targets.keyboardContainer.layoutParams as LinearLayout.LayoutParams
        val useTwoRows = prefs.twoRowCandidates && targets.candidateBar.hasCandidates
        val barBaseHeight = if (useTwoRows) context.dp(80) else context.dp(46)
        if (layerController.isOverlayLayer()) {
            targets.candidateBar.isVisible = false
            targets.keyboardContainer.isVisible = true
            kbdLp.height = context.dp(46) + kbdHeight
        } else if (expanded) {
            targets.candidateBar.isVisible = true
            barLp.height = barBaseHeight + kbdHeight
            targets.keyboardContainer.isVisible = false
        } else {
            targets.candidateBar.isVisible = true
            barLp.height = barBaseHeight
            kbdLp.height = kbdHeight
            targets.keyboardContainer.isVisible = true
        }
        targets.candidateBar.layoutParams = barLp
        targets.keyboardContainer.layoutParams = kbdLp
        targets.scaledImeContainer.requestLayout()

        val unscaledTotalHeight = (if (targets.candidateBar.isVisible) barLp.height else 0) +
            (if (targets.keyboardContainer.isVisible) kbdLp.height else 0)
        val visualTotalHeight = (unscaledTotalHeight * targets.scaledImeContainer.contentScale).roundToInt()
        targets.oneHandedSidePanel.updateHeightIfVisible(visualTotalHeight)
    }

    fun keyboardHeightPx(context: Context, prefs: PreferencesRepository): Int {
        val isLandscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val baseDp = if (isLandscape) 176 else 250
        return context.dp((baseDp * prefs.keyboardHeightScale / 100f).toInt())
    }

    internal data class OneHandedLayoutMetrics(
        val unscaledWidthPx: Int,
        val shellWidthPx: Int,
        val emptyWidthPx: Int,
        val contentScale: Float,
    )

    companion object {
        internal fun computeOneHandedMetrics(
            containerWidthPx: Int,
            mode: OneHandedMode,
            scalePercent: Int,
            minEmptyWidthPx: Int,
            minShellWidthPx: Int,
        ): OneHandedLayoutMetrics {
            if (mode == OneHandedMode.OFF || containerWidthPx <= 0) {
                return OneHandedLayoutMetrics(
                    unscaledWidthPx = 0,
                    shellWidthPx = ViewGroup.LayoutParams.MATCH_PARENT,
                    emptyWidthPx = 0,
                    contentScale = 1f,
                )
            }
            val desiredScale = scalePercent / 100f
            val rawShellWidth = (containerWidthPx * desiredScale).toInt()
            val maxEmpty = (containerWidthPx - minShellWidthPx).coerceAtLeast(0)
            val emptyWidth = (containerWidthPx - rawShellWidth)
                .coerceAtLeast(minEmptyWidthPx)
                .coerceAtMost(maxEmpty)
            val shellWidth = (containerWidthPx - emptyWidth).coerceAtLeast(1)
            val effectiveScale = (shellWidth.toFloat() / containerWidthPx.toFloat()).coerceIn(0.5f, 1f)
            return OneHandedLayoutMetrics(
                unscaledWidthPx = containerWidthPx,
                shellWidthPx = shellWidth,
                emptyWidthPx = emptyWidth,
                contentScale = effectiveScale,
            )
        }
    }
}
