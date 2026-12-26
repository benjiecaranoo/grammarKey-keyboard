package com.mcode.grammarkey.ai

data class CatalogModel(val name: String, val size: String, val note: String)

/**
 * A short list of models that run well on a laptop or phone-sized server.
 * Sizes are approximate - the server reports the real download size.
 */
object LocalModelCatalog {

    val MODELS: List<CatalogModel> = listOf(
        CatalogModel("llama3.2:1b", "1.3 GB", "smallest, fast on a laptop"),
        CatalogModel("llama3.2:3b", "2.0 GB", "good default for a laptop"),
        CatalogModel("llama3.2", "2.0 GB", "latest Llama, balanced"),
        CatalogModel("llama3.1:8b", "4.7 GB", "stronger, needs ~6 GB RAM"),
        CatalogModel("qwen2.5:3b", "1.9 GB", "excellent at writing"),
        CatalogModel("qwen2.5:7b", "4.7 GB", "strong writing quality"),
        CatalogModel("qwen2.5", "4.7 GB", "latest Qwen, multilingual"),
        CatalogModel("qwen2.5-coder:7b", "4.7 GB", "code focused"),
        CatalogModel("gemma3:1b", "0.8 GB", "tiny, good for phones"),
        CatalogModel("gemma3:4b", "3.3 GB", "strong for its size"),
        CatalogModel("gemma3", "4.3 GB", "latest Gemma"),
        CatalogModel("phi4", "9.0 GB", "Microsoft, good reasoning"),
        CatalogModel("phi3.5", "7.6 GB", "small, capable"),
        CatalogModel("mistral", "7.1 GB", "classic Mistral"),
        CatalogModel("deepseek-r1:1.5b", "1.1 GB", "reasoning, distilled"),
        CatalogModel("codellama", "3.8 GB", "code completion"),
        CatalogModel("llava", "7.0 GB", "vision + text"),
        CatalogModel("tinyllama", "638 MB", "very small"),
        CatalogModel("nomic-embed-text", "274 MB", "embeddings only")
    )
}
