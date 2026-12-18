package io.github.suniumion.godanist.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImeLayerControllerTest {

    @Test
    fun openSymbolsGuardsRepeatedCallsAndRestoresUnderlyingLayer() {
        val controller = ImeLayerController()
        assertEquals(ActiveLayer.GODAN, controller.activeLayer)

        controller.openSymbols()
        assertEquals(ActiveLayer.SYMBOLS, controller.activeLayer)
        assertTrue(controller.isOverlayLayer())

        // Calling openSymbols() while already on SYMBOLS must not overwrite return layer
        controller.openSymbols()
        assertEquals(ActiveLayer.SYMBOLS, controller.activeLayer)

        controller.closeSymbols()
        assertEquals(ActiveLayer.GODAN, controller.activeLayer)
        assertFalse(controller.isOverlayLayer())
    }

    @Test
    fun switchingBetweenOverlaysPreservesOriginalTextLayer() {
        val controller = ImeLayerController()
        controller.openClipboard()
        assertEquals(ActiveLayer.CLIPBOARD, controller.activeLayer)

        // Opening symbols from clipboard still remembers GODAN as the underlying text layer
        controller.openSymbols()
        assertEquals(ActiveLayer.SYMBOLS, controller.activeLayer)
        controller.closeSymbols()
        assertEquals(ActiveLayer.GODAN, controller.activeLayer)

        assertTrue(controller.openTextEditing())
        assertFalse(controller.openTextEditing())
        controller.closeTextEditing()
        assertEquals(ActiveLayer.GODAN, controller.activeLayer)
    }
}
