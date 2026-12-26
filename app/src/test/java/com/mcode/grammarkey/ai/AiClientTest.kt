package com.mcode.grammarkey.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiClientTest {

    @Test
    fun parsesOpenAiModelList() {
        val json = """{"object":"list","data":[{"id":"gpt-4o-mini"},{"id":"gpt-4o"},{"id":"o3-mini"}]}"""
        assertEquals(listOf("gpt-4o", "gpt-4o-mini", "o3-mini"), AiClient.parseModels(json))
    }

    @Test
    fun parsesOllamaModelList() {
        val json = """{"models":[{"name":"llama3.2:latest"},{"name":"qwen2.5:7b"}]}"""
        assertEquals(listOf("llama3.2:latest", "qwen2.5:7b"), AiClient.parseModels(json))
    }

    @Test
    fun parsesAnthropicModelList() {
        val json = """{"data":[{"id":"claude-sonnet-4"},{"id":"claude-opus-4"}],"has_more":false}"""
        assertEquals(listOf("claude-opus-4", "claude-sonnet-4"), AiClient.parseModels(json))
    }

    @Test
    fun handlesPlainArray() {
        assertEquals(listOf("model-a", "model-b"), AiClient.parseModels("""["model-a","model-b"]"""))
    }

    @Test
    fun ignoresGarbage() {
        assertTrue(AiClient.parseModels("not json at all").isEmpty())
        assertTrue(AiClient.parseModels("{}").isEmpty())
    }

    @Test
    fun keepsUniqueIds() {
        val json = """{"data":[{"id":"a"},{"id":"a"},{"id":"b"}]}"""
        assertEquals(listOf("a", "b"), AiClient.parseModels(json))
    }
}
