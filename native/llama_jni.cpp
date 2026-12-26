#include <jni.h>
#include <algorithm>
#include <cstring>
#include <string>
#include <thread>
#include <vector>

#include "llama.h"

namespace {

struct Model {
    llama_model * model = nullptr;
    llama_context * ctx = nullptr;
};

std::string toStd(JNIEnv * env, jstring s) {
    if (!s) return std::string();
    const char * chars = env->GetStringUTFChars(s, nullptr);
    std::string out(chars ? chars : "");
    if (chars) env->ReleaseStringUTFChars(s, chars);
    return out;
}

// Uses the model's own chat template when it ships one, otherwise falls back
// to ChatML, which the small instruct models understand well enough.
std::string buildPrompt(llama_model * model, const std::string & system, const std::string & user) {
    std::vector<llama_chat_message> messages;
    if (!system.empty()) {
        llama_chat_message m;
        m.role = "system";
        m.content = system.c_str();
        messages.push_back(m);
    }
    {
        llama_chat_message m;
        m.role = "user";
        m.content = user.c_str();
        messages.push_back(m);
    }

    const char * tmpl = llama_model_chat_template(model, nullptr);
    if (tmpl != nullptr) {
        int32_t needed = llama_chat_apply_template(
            tmpl, messages.data(), messages.size(), true, nullptr, 0);
        if (needed > 0) {
            std::vector<char> buffer((size_t) needed + 1, 0);
            int32_t written = llama_chat_apply_template(
                tmpl, messages.data(), messages.size(), true, buffer.data(), (int32_t) buffer.size());
            if (written > 0) return std::string(buffer.data(), (size_t) written);
        }
    }

    std::string out;
    if (!system.empty()) out += "<|im_start|>system\n" + system + "\n<|im_end|>\n";
    out += "<|im_start|>user\n" + user + "<|im_end|>\n<|im_start|>assistant\n";
    return out;
}

} // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_com_mcode_grammarkey_ondevice_LlamaNative_nativeVersion(JNIEnv * env, jobject) {
    return env->NewStringUTF("grammarkey-llama");
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_mcode_grammarkey_ondevice_LlamaNative_nativeLoadModel(JNIEnv * env, jobject, jstring path) {
    const std::string modelPath = toStd(env, path);
    if (modelPath.empty()) return 0;

    llama_backend_init();

    auto * holder = new Model();

    llama_model_params modelParams = llama_model_default_params();
    modelParams.n_gpu_layers = 0; // CPU only: reliable on every phone
    holder->model = llama_model_load_from_file(modelPath.c_str(), modelParams);
    if (holder->model == nullptr) {
        delete holder;
        return 0;
    }

    llama_context_params ctxParams = llama_context_default_params();
    ctxParams.n_ctx = 2048;
    ctxParams.n_batch = 512;
    ctxParams.n_threads = (int32_t) std::max(2u, std::thread::hardware_concurrency());
    ctxParams.n_threads_batch = ctxParams.n_threads;
    holder->ctx = llama_init_from_model(holder->model, ctxParams);
    if (holder->ctx == nullptr) {
        llama_model_free(holder->model);
        delete holder;
        return 0;
    }

    return (jlong) holder;
}

extern "C" JNIEXPORT void JNICALL
Java_com_mcode_grammarkey_ondevice_LlamaNative_nativeFreeModel(JNIEnv * env, jobject, jlong handle) {
    auto * holder = (Model *) handle;
    if (holder == nullptr) return;
    if (holder->ctx) llama_free(holder->ctx);
    if (holder->model) llama_model_free(holder->model);
    delete holder;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_mcode_grammarkey_ondevice_LlamaNative_nativeGenerate(
    JNIEnv * env,
    jobject,
    jlong handle,
    jstring jsystem,
    jstring jprompt,
    jint maxTokens,
    jfloat temperature
) {
    auto * holder = (Model *) handle;
    if (holder == nullptr || holder->model == nullptr || holder->ctx == nullptr) {
        return env->NewStringUTF("");
    }

    const llama_vocab * vocab = llama_model_get_vocab(holder->model);

    const std::string system = toStd(env, jsystem);
    const std::string user = toStd(env, jprompt);
    const std::string prompt = buildPrompt(holder->model, system, user);

    int32_t tokenCount = llama_tokenize(
        vocab, prompt.c_str(), (int32_t) prompt.size(), nullptr, 0, true, false);
    if (tokenCount <= 0) return env->NewStringUTF("");

    std::vector<llama_token> tokens((size_t) tokenCount);
    llama_tokenize(
        vocab, prompt.c_str(), (int32_t) prompt.size(), tokens.data(), tokenCount, true, false);

    llama_sampler_chain_params chainParams = llama_sampler_chain_default_params();
    chainParams.no_perf = true;
    llama_sampler * chain = llama_sampler_chain_init(chainParams);
    llama_sampler_chain_add(chain, llama_sampler_init_top_k(40));
    llama_sampler_chain_add(chain, llama_sampler_init_top_p(0.95f, 1));
    llama_sampler_chain_add(chain, llama_sampler_init_temp(temperature));
    llama_sampler_chain_add(chain, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));

    llama_batch_ext * batch = llama_batch_ext_init(holder->ctx);
    if (batch == nullptr) {
        llama_sampler_free(chain);
        return env->NewStringUTF("");
    }

    for (int32_t i = 0; i < tokenCount; i++) {
        int32_t idx = llama_batch_ext_add_token(batch, 0, tokens[i]);
        if (idx < 0) break;
        llama_pos pos = (llama_pos) i;
        llama_batch_ext_set_pos(batch, idx, &pos);
    }
    llama_process(holder->ctx, LLAMA_PROCESS_TYPE_DECODE, batch);

    std::string out;
    const int limit = maxTokens > 0 ? (int) maxTokens : 256;
    llama_pos position = (llama_pos) tokenCount;

    for (int i = 0; i < limit; i++) {
        llama_token id = llama_sampler_sample(chain, holder->ctx, -1);
        if (llama_vocab_is_eog(vocab, id)) break;
        llama_sampler_accept(chain, id);

        char buffer[512];
        int32_t written = llama_token_to_piece(
            vocab, id, buffer, (int32_t) sizeof(buffer), 0, false);
        if (written > 0) out.append(buffer, (size_t) written);

        llama_batch_ext_clear(batch);
        int32_t idx = llama_batch_ext_add_token(batch, 0, id);
        if (idx < 0) break;
        llama_pos pos = position++;
        llama_batch_ext_set_pos(batch, idx, &pos);
        if (llama_process(holder->ctx, LLAMA_PROCESS_TYPE_DECODE, batch) != 0) break;
    }

    llama_batch_ext_free(batch);
    llama_sampler_free(chain);
    return env->NewStringUTF(out.c_str());
}
