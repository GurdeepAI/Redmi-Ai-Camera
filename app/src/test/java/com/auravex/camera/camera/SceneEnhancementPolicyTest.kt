package com.auravex.camera.camera

import org.junit.Assert.assertEquals
import org.junit.Test

class SceneEnhancementPolicyTest {
    @Test fun detectsPortraitAndUsesConservativeSkinSettings() {
        val scene = SceneEnhancementPolicy.choose(listOf("Person" to 0.91f, "Clothing" to 0.7f))
        assertEquals("Portrait", scene.first)
        val settings = SceneEnhancementPolicy.settings(scene.first).bounded()
        assertEquals(0.08f, settings.sharpening, 0f)
        assertEquals(0.18f, settings.denoise, 0f)
    }

    @Test fun choosesNightAndRaisesDenoiseWithoutAggressiveSharpening() {
        val scene = SceneEnhancementPolicy.choose(listOf("Night" to 0.88f, "Building" to 0.6f))
        assertEquals("Night / Indoor", scene.first)
        val settings = SceneEnhancementPolicy.settings(scene.first)
        assertEquals(0.72f, settings.denoise, 0f)
        assertEquals(0.10f, settings.sharpening, 0f)
    }

    @Test fun detectsLandscapeFoodAndDocuments() {
        assertEquals("Landscape", SceneEnhancementPolicy.choose(listOf("Mountain" to 0.8f)).first)
        assertEquals("Food", SceneEnhancementPolicy.choose(listOf("Food" to 0.8f)).first)
        assertEquals("Document", SceneEnhancementPolicy.choose(listOf("Document" to 0.8f)).first)
    }

    @Test fun fallsBackToGeneralWhenConfidenceIsLow() {
        assertEquals("General", SceneEnhancementPolicy.choose(listOf("Object" to 0.2f)).first)
        assertEquals("General", SceneEnhancementPolicy.choose(emptyList()).first)
    }

    @Test fun allSceneSettingsStayWithinGpuBounds() {
        listOf("Night / Indoor", "Portrait", "Landscape", "Food", "Document", "General")
            .forEach { assertEquals(SceneEnhancementPolicy.settings(it), SceneEnhancementPolicy.settings(it).bounded()) }
    }
}