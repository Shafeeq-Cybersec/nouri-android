package app.nouri

import org.junit.Assert.assertEquals
import org.junit.Test

class GeminiModelsTest {
    @Test fun flashLiteIsFirstAndAllPresetsArePinned() {
        val presets = listOf("gemini-3.5-flash-lite", "gemini-3.6-flash", "gemini-3.8-flash")
        assertEquals(presets, Provider.Gemini.models)
        for (id in presets) {
            assertEquals(id, GeminiModels.restore(id))
            assertEquals(id, GeminiModels.restore("models/$id"))
        }
    }

    @Test fun oldHintsChangeOnlyForGoogle() {
        for (id in listOf("gemini-helium", "gemini-4-neon", "gemini-4-carbon", "gemini-2.5-pro",
            "gemini-3.1-flash-lite", "gemini-flash-latest", "models/gemini-flash-lite-latest")) {
            assertEquals("gemini-3.5-flash-lite", currentModel(Provider.Gemini.endpoint, id))
            assertEquals(id, currentModel("https://example.org/v1/chat/completions", id))
        }
        assertEquals("custom", currentModel(Provider.Gemini.endpoint, "custom"))
    }
}
