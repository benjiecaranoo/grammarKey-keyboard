package com.mcode.grammarkey.ondevice

/**
 * Models that run comfortably on a phone. Sizes are the published download
 * size of the quantised build.
 */
data class OnDeviceModel(
    val id: String,
    val label: String,
    val fileName: String,
    val url: String,
    val sizeBytes: Long,
    val note: String
)

object OnDeviceCatalog {

    val MODELS: List<OnDeviceModel> = listOf(
        OnDeviceModel(
            "qwen2.5-0.5b", "Qwen2.5 0.5B Instruct", "qwen2.5-0.5b-instruct-q4_k_m.gguf",
            "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q4_k_m.gguf",
            398_000_000L, "smallest and fastest - good first choice"
        ),
        OnDeviceModel(
            "smollm2-1.7b", "SmolLM2 1.7B Instruct", "smollm2-1.7b-instruct-q4_k_m.gguf",
            "https://huggingface.co/HuggingFaceTB/SmolLM2-1.7B-Instruct-GGUF/resolve/main/smollm2-1.7b-instruct-q4_k_m.gguf",
            1_120_000_000L, "good quality for its size"
        ),
        OnDeviceModel(
            "llama-3.2-1b", "Llama 3.2 1B Instruct", "Llama-3.2-1B-Instruct-Q4_K_M.gguf",
            "https://huggingface.co/unsloth/Llama-3.2-1B-Instruct-GGUF/resolve/main/Llama-3.2-1B-Instruct-Q4_K_M.gguf",
            808_000_000L, "solid general model"
        ),
        OnDeviceModel(
            "gemma-2-2b", "Gemma 2 2B Instruct", "gemma-2-2b-it-Q4_K_M.gguf",
            "https://huggingface.co/bartowski/gemma-2-2b-it-GGUF/resolve/main/gemma-2-2b-it-Q4_K_M.gguf",
            1_700_000_000L, "Google model, fluent writing"
        ),
        OnDeviceModel(
            "phi-3.5-mini", "Phi 3.5 Mini Instruct", "Phi-3.5-mini-instruct-Q4_K_M.gguf",
            "https://huggingface.co/bartowski/Phi-3.5-mini-instruct-GGUF/resolve/main/Phi-3.5-mini-instruct-Q4_K_M.gguf",
            2_390_000_000L, "Microsoft model, strong reasoning"
        ),
        OnDeviceModel(
            "llama-3.2-3b", "Llama 3.2 3B Instruct", "Llama-3.2-3B-Instruct-Q4_K_M.gguf",
            "https://huggingface.co/unsloth/Llama-3.2-3B-Instruct-GGUF/resolve/main/Llama-3.2-3B-Instruct-Q4_K_M.gguf",
            2_010_000_000L, "best quality, needs a recent phone"
        )
    )

    fun byId(id: String): OnDeviceModel? = MODELS.firstOrNull { it.id == id }
}
