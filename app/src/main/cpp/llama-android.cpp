#include <jni.h>
#include <android/log.h>
#include <string>
#include <vector>
#include <atomic>
#include <sstream>
#include <algorithm>
#include <unistd.h>
#include <sys/resource.h>

#include "llama.h"
#include "common.h"
#include "sampling.h"

#define LOG_TAG "BeMyEyesLlama"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#define LOGD(...) __android_log_print(ANDROID_LOG_DEBUG, LOG_TAG, __VA_ARGS__)

namespace {

struct LlamaEngineInstance {
    llama_model *model = nullptr;
    llama_context *ctx = nullptr;
    const llama_vocab *vocab = nullptr;
    std::atomic<bool> stop_flag{false};
    int n_threads = 4;
    int n_ctx = 1536;
};

static void android_llama_log_callback(ggml_log_level level, const char *text, void *user_data) {
    if (!text) return;
    if (level == GGML_LOG_LEVEL_ERROR) {
        LOGE("%s", text);
    } else if (level == GGML_LOG_LEVEL_WARN) {
        LOGI("%s", text);
    } else {
        LOGD("%s", text);
    }
}

static bool is_valid_utf8(const char *string) {
    if (!string) return true;
    const auto *bytes = (const unsigned char *) string;
    while (*bytes != 0x00) {
        int num = 0;
        if ((*bytes & 0x80) == 0x00) {
            num = 1;
        } else if ((*bytes & 0xE0) == 0xC0) {
            num = 2;
        } else if ((*bytes & 0xF0) == 0xE0) {
            num = 3;
        } else if ((*bytes & 0xF8) == 0xF0) {
            num = 4;
        } else {
            return false;
        }
        bytes += 1;
        for (int i = 1; i < num; ++i) {
            if ((*bytes & 0xC0) != 0x80) return false;
            bytes += 1;
        }
    }
    return true;
}

} // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_bemyeyes_app_ai_LlamaEngine_nativeInitModel(
        JNIEnv *env,
        jobject /*thiz*/,
        jstring jmodelPath,
        jint numThreads,
        jint contextSize
) {
    if (jmodelPath == nullptr) {
        LOGE("nativeInitModel: modelPath is null");
        return 0;
    }

    const char *model_path = env->GetStringUTFChars(jmodelPath, nullptr);
    if (!model_path) {
        LOGE("nativeInitModel: failed to get string UTF chars");
        return 0;
    }

    LOGI("nativeInitModel: loading model from %s (threads: %d, ctx: %d)", model_path, numThreads, contextSize);

    // Set llama logging callback
    llama_log_set(android_llama_log_callback, nullptr);

    // Initialize backend
    llama_backend_init();

    llama_model_params model_params = llama_model_default_params();
    model_params.n_gpu_layers = 0; // CPU inference on MediaTek Helio G90

    llama_model *model = llama_model_load_from_file(model_path, model_params);
    env->ReleaseStringUTFChars(jmodelPath, model_path);

    if (!model) {
        LOGE("nativeInitModel: llama_model_load_from_file failed");
        return 0;
    }

    int actual_threads = numThreads > 0 ? numThreads : 4;
    int actual_ctx = contextSize > 0 ? contextSize : 1536;

    llama_context_params ctx_params = llama_context_default_params();
    ctx_params.n_ctx = actual_ctx;
    ctx_params.n_batch = 512;
    ctx_params.n_ubatch = 512;
    ctx_params.n_threads = actual_threads;
    ctx_params.n_threads_batch = actual_threads;

    llama_context *ctx = llama_init_from_model(model, ctx_params);
    if (!ctx) {
        LOGE("nativeInitModel: llama_init_from_model failed");
        llama_model_free(model);
        return 0;
    }

    auto *inst = new LlamaEngineInstance();
    inst->model = model;
    inst->ctx = ctx;
    inst->vocab = llama_model_get_vocab(model);
    inst->n_threads = actual_threads;
    inst->n_ctx = actual_ctx;
    inst->stop_flag.store(false);

    LOGI("nativeInitModel: model successfully initialized. Handle: %p", inst);
    return reinterpret_cast<jlong>(inst);
}

JNIEXPORT jstring JNICALL
Java_com_bemyeyes_app_ai_LlamaEngine_nativeGenerate(
        JNIEnv *env,
        jobject /*thiz*/,
        jlong handle,
        jstring jprompt,
        jint maxTokens,
        jfloat temperature,
        jobject jcallback
) {
    if (handle == 0) {
        LOGE("nativeGenerate: handle is null (0)");
        return env->NewStringUTF("Error: model handle is not initialized.");
    }
    if (jprompt == nullptr) {
        LOGE("nativeGenerate: prompt is null");
        return env->NewStringUTF("Error: prompt is null.");
    }

    auto *inst = reinterpret_cast<LlamaEngineInstance *>(handle);
    if (!inst->model || !inst->ctx || !inst->vocab) {
        LOGE("nativeGenerate: invalid instance internals");
        return env->NewStringUTF("Error: invalid model instance.");
    }

    inst->stop_flag.store(false);

    jmethodID mid_on_token = nullptr;
    if (jcallback != nullptr) {
        jclass bridge_cls = env->FindClass("com/bemyeyes/app/ai/LlamaEngine$TokenBridge");
        if (bridge_cls != nullptr) {
            mid_on_token = env->GetMethodID(bridge_cls, "onTokenChunk", "(Ljava/lang/String;)V");
            env->DeleteLocalRef(bridge_cls);
        }
        if (env->ExceptionCheck()) {
            env->ExceptionClear();
            LOGE("nativeGenerate: failed to resolve TokenBridge.onTokenChunk method");
            mid_on_token = nullptr;
        } else if (mid_on_token != nullptr) {
            LOGI("nativeGenerate: successfully resolved TokenBridge.onTokenChunk mid=%p", mid_on_token);
        }
    }

    const char *prompt_chars = env->GetStringUTFChars(jprompt, nullptr);
    if (!prompt_chars) {
        return env->NewStringUTF("Error: failed to read prompt chars.");
    }
    std::string prompt_str(prompt_chars);
    env->ReleaseStringUTFChars(jprompt, prompt_chars);

    // Initialize sampler
    common_params_sampling sparams;
    sparams.temp = (temperature > 0.0f) ? temperature : 0.7f;
    common_sampler *sampler = common_sampler_init(inst->model, sparams);
    if (!sampler) {
        LOGE("nativeGenerate: failed to initialize common_sampler");
        return env->NewStringUTF("Error: failed to create sampler.");
    }

    // Tokenize input prompt
    std::vector<llama_token> prompt_tokens = common_tokenize(inst->ctx, prompt_str, true, true);
    if (prompt_tokens.empty()) {
        common_sampler_free(sampler);
        return env->NewStringUTF("");
    }

    const int max_batch_capacity = inst->n_ctx - 16;
    if ((int) prompt_tokens.size() > max_batch_capacity) {
        // Truncate to fit inside context window
        prompt_tokens.erase(prompt_tokens.begin(), prompt_tokens.begin() + (prompt_tokens.size() - max_batch_capacity));
    }

    setpriority(PRIO_PROCESS, 0, -10);

    // Clear previous KV cache memory
    llama_memory_clear(llama_get_memory(inst->ctx), false);

    // Decode prompt tokens in responsive batches (128 tokens) for optimal GEMM throughput and cancellation responsiveness
    common_batch batch(inst->ctx);
    int current_pos = 0;
    const int batch_chunk_size = 128;
    LOGI("nativeGenerate: prompt tokens: %zu. Decoding prompt in %d-token chunks...", prompt_tokens.size(), batch_chunk_size);

    for (int i = 0; i < (int) prompt_tokens.size(); i += batch_chunk_size) {
        if (inst->stop_flag.load()) {
            LOGI("nativeGenerate: prompt decode cancelled by stop request at token %d/%zu", i, prompt_tokens.size());
            break;
        }

        const int cur_batch_size = std::min((int) prompt_tokens.size() - i, batch_chunk_size);
        batch.clear();

        for (int j = 0; j < cur_batch_size; j++) {
            const llama_token token_id = prompt_tokens[i + j];
            const llama_pos pos = current_pos + j;
            const bool want_logit = (i + j == (int) prompt_tokens.size() - 1);
            batch.add(token_id, pos, 0, want_logit);
        }

        int decode_res = llama_process(inst->ctx, LLAMA_PROCESS_TYPE_DECODE, batch.get());
        if (decode_res != 0) {
            LOGE("nativeGenerate: prompt decode failed w/ code %d", decode_res);
            common_sampler_free(sampler);
            return env->NewStringUTF("Error: llama_decode failed on prompt.");
        }

        current_pos += cur_batch_size;
        LOGI("nativeGenerate: prompt progress: %d/%zu tokens processed", current_pos, prompt_tokens.size());
    }
    const int actual_max_tokens = maxTokens > 0 ? maxTokens : 256;
    LOGI("nativeGenerate: prompt decode complete. Starting token generation loop (maxTokens: %d)...", actual_max_tokens);

    // Autoregressive generation loop
    std::ostringstream response_stream;
    std::string cached_token_chars;

    for (int step = 0; step < actual_max_tokens; step++) {
        if (inst->stop_flag.load()) {
            LOGI("nativeGenerate: generation stopped by user request at step %d", step);
            break;
        }

        if (current_pos >= inst->n_ctx - 2) {
            LOGI("nativeGenerate: reached context limit (%d)", inst->n_ctx);
            break;
        }

        llama_token new_token_id = common_sampler_sample(sampler, inst->ctx, -1);
        common_sampler_accept(sampler, new_token_id, true);

        // Check for end of generation / sequence
        if (llama_vocab_is_eog(inst->vocab, new_token_id)) {
            LOGD("nativeGenerate: EOG token encountered: %d", new_token_id);
            break;
        }

        std::string piece = common_token_to_piece(inst->ctx, new_token_id);
        LOGI("nativeGenerate: step %d token %d '%s'", step, new_token_id, piece.c_str());
        cached_token_chars += piece;
        if (is_valid_utf8(cached_token_chars.c_str())) {
            response_stream << cached_token_chars;
            if (mid_on_token != nullptr && jcallback != nullptr) {
                jstring jchunk = env->NewStringUTF(cached_token_chars.c_str());
                if (jchunk != nullptr) {
                    env->CallVoidMethod(jcallback, mid_on_token, jchunk);
                    env->DeleteLocalRef(jchunk);
                    if (env->ExceptionCheck()) {
                        env->ExceptionClear();
                        inst->stop_flag.store(true);
                        break;
                    }
                }
            }
            cached_token_chars.clear();
        }

        // Decode new token into KV cache
        batch.clear();
        batch.add(new_token_id, current_pos, 0, true);
        int decode_res = llama_process(inst->ctx, LLAMA_PROCESS_TYPE_DECODE, batch.get());
        if (decode_res != 0) {
            LOGE("nativeGenerate: token decode failed at pos %d w/ code %d", current_pos, decode_res);
            break;
        }
        current_pos++;
    }

    if (!cached_token_chars.empty() && is_valid_utf8(cached_token_chars.c_str())) {
        response_stream << cached_token_chars;
        if (mid_on_token != nullptr && jcallback != nullptr) {
            jstring jchunk = env->NewStringUTF(cached_token_chars.c_str());
            if (jchunk != nullptr) {
                env->CallVoidMethod(jcallback, mid_on_token, jchunk);
                env->DeleteLocalRef(jchunk);
                if (env->ExceptionCheck()) {
                    env->ExceptionClear();
                }
            }
        }
        cached_token_chars.clear();
    }

    common_sampler_free(sampler);

    std::string final_str = response_stream.str();
    return env->NewStringUTF(final_str.c_str());
}

JNIEXPORT void JNICALL
Java_com_bemyeyes_app_ai_LlamaEngine_nativeStop(
        JNIEnv * /*env*/,
        jobject /*thiz*/,
        jlong handle
) {
    if (handle != 0) {
        auto *inst = reinterpret_cast<LlamaEngineInstance *>(handle);
        inst->stop_flag.store(true);
        LOGI("nativeStop: stop requested for handle %p", inst);
    }
}

JNIEXPORT void JNICALL
Java_com_bemyeyes_app_ai_LlamaEngine_nativeFreeModel(
        JNIEnv * /*env*/,
        jobject /*thiz*/,
        jlong handle
) {
    if (handle != 0) {
        auto *inst = reinterpret_cast<LlamaEngineInstance *>(handle);
        LOGI("nativeFreeModel: freeing resources for handle %p", inst);
        if (inst->ctx) {
            llama_free(inst->ctx);
            inst->ctx = nullptr;
        }
        if (inst->model) {
            llama_model_free(inst->model);
            inst->model = nullptr;
        }
        delete inst;
    }
}

} // extern "C"
