package io.github.suniumion.godanist.ime

import android.view.ViewGroup
import io.github.suniumion.godanist.settings.OneHandedMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImeAppearanceLayoutTest {

    @Test
    fun fullWidthModeUsesMatchParentWithoutFixedUnscaledWidth() {
        val metrics = ImeAppearanceController.computeOneHandedMetrics(
            containerWidthPx = 1080,
            mode = OneHandedMode.OFF,
            scalePercent = 85,
            minEmptyWidthPx = 120,
            minShellWidthPx = 540,
        )

        assertEquals(0, metrics.unscaledWidthPx)
        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, metrics.shellWidthPx)
        assertEquals(0, metrics.emptyWidthPx)
        assertEquals(1f, metrics.contentScale)
    }

    @Test
    fun oneHandedModeFitsContainerWidthOnStandardAndNarrowSplitScreenWindows() {
        val standard = ImeAppearanceController.computeOneHandedMetrics(
            containerWidthPx = 1080,
            mode = OneHandedMode.RIGHT,
            scalePercent = 85,
            minEmptyWidthPx = 120,
            minShellWidthPx = 540,
        )
        assertEquals(1080, standard.unscaledWidthPx)
        assertEquals(1080, standard.shellWidthPx + standard.emptyWidthPx)
        assertTrue(standard.contentScale in 0.5f..1f)

        val splitScreen = ImeAppearanceController.computeOneHandedMetrics(
            containerWidthPx = 600,
            mode = OneHandedMode.LEFT,
            scalePercent = 85,
            minEmptyWidthPx = 120,
            minShellWidthPx = 540,
        )
        assertEquals(600, splitScreen.unscaledWidthPx)
        assertEquals(600, splitScreen.shellWidthPx + splitScreen.emptyWidthPx)
        assertEquals(540, splitScreen.shellWidthPx)
        assertEquals(60, splitScreen.emptyWidthPx)
        assertTrue(splitScreen.contentScale in 0.5f..1f)
    }
}
