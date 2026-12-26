package com.mcode.grammarkey.ondevice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The catalog drives the on-device install flow, so a typo in an id or a
 * broken link would only show up on the phone. These checks catch that early.
 */
class OnDeviceCatalogTest {

    @Test
    fun idsAreUnique() {
        val ids = OnDeviceCatalog.MODELS.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun everyModelHasAUsableGguFile() {
        for (model in OnDeviceCatalog.MODELS) {
            assertTrue(model.label + " has no .gguf file", model.fileName.endsWith(".gguf"))
            assertTrue(
                model.label + " url does not point at " + model.fileName,
                model.url.contains(model.fileName)
            )
            assertTrue(model.label + " is not served over https", model.url.startsWith("https://"))
        }
    }

    @Test
    fun everyModelIsDescribed() {
        for (model in OnDeviceCatalog.MODELS) {
            assertTrue(model.label + " has no size", model.sizeBytes > 0)
            assertTrue("a model has no label", model.label.isNotBlank())
            assertTrue(model.label + " has no note", model.note.isNotBlank())
        }
    }

    @Test
    fun byIdFindsTheModel() {
        for (model in OnDeviceCatalog.MODELS) {
            assertEquals(model, OnDeviceCatalog.byId(model.id))
        }
        assertEquals(null, OnDeviceCatalog.byId("does-not-exist"))
    }
}
