#include <jni.h>

#include <atomic>
#include <cstdint>
#include <filesystem>
#include <memory>
#include <mutex>
#include <sstream>
#include <stdexcept>
#include <string>
#include <string_view>

#include "engine.h"
#include "uci.h"

namespace {
JavaVM* g_vm = nullptr;
jobject g_callback = nullptr;
std::unique_ptr<Stockfish::Engine> g_engine;
std::mutex g_engine_mutex;
std::atomic<bool> g_searching{false};

void setEngineOption(const char* name, const std::string& value) {
    if (!g_engine) return;
    std::istringstream stream(std::string("name ") + name + " value " + value);
    g_engine->get_options().setoption(stream);
}

void attachCallback(const char* line) {
    if (!g_vm || !g_callback) return;
    JNIEnv* env = nullptr;
    bool detached = false;
    jint result = g_vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6);
    if (result == JNI_EDETACHED) {
        if (g_vm->AttachCurrentThread(&env, nullptr) != JNI_OK) return;
        detached = true;
    }
    jclass cls = env->GetObjectClass(g_callback);
    jmethodID method = env->GetMethodID(cls, "onEngineLine", "(Ljava/lang/String;)V");
    if (!method || env->ExceptionCheck()) {
        env->ExceptionClear();
        env->DeleteLocalRef(cls);
        if (detached) g_vm->DetachCurrentThread();
        return;
    }
    jstring value = env->NewStringUTF(line);
    env->CallVoidMethod(g_callback, method, value);
    if (env->ExceptionCheck()) env->ExceptionClear();
    env->DeleteLocalRef(value);
    env->DeleteLocalRef(cls);
    if (detached) g_vm->DetachCurrentThread();
}
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_jjchess_assistant_engine_PikafishNative_nativeInitialize(
    JNIEnv* env, jobject self, jobject callback, jstring networkPath) {
    std::lock_guard<std::mutex> lock(g_engine_mutex);
    env->GetJavaVM(&g_vm);
    if (g_engine) {
        g_engine->stop();
        g_engine->wait_for_search_finished();
        g_engine.reset();
    }
    if (g_callback) {
        env->DeleteGlobalRef(g_callback);
        g_callback = nullptr;
    }
    g_callback = env->NewGlobalRef(callback);
    try {
        g_engine = std::make_unique<Stockfish::Engine>();
        setEngineOption("MultiPV", "3");
        setEngineOption("Threads", "1");
        setEngineOption("Hash", "16");
        if (networkPath) {
            const char* utf = env->GetStringUTFChars(networkPath, nullptr);
            if (!utf) throw std::runtime_error("Could not read NNUE path");
            try {
                g_engine->load_network(std::filesystem::path(utf));
            } catch (...) {
                env->ReleaseStringUTFChars(networkPath, utf);
                throw;
            }
            env->ReleaseStringUTFChars(networkPath, utf);
        }

        g_engine->set_on_update_full([](const Stockfish::Engine::InfoFull& info) {
            std::ostringstream out;
            out << "info depth " << info.depth
                << " seldepth " << info.selDepth
                << " multipv " << info.multiPV
                << " score " << Stockfish::UCIEngine::format_score(info.score)
                << " nodes " << info.nodes
                << " nps " << info.nps
                << " pv " << info.pv;
            attachCallback(out.str().c_str());
        });
        g_engine->set_on_bestmove([](std::string_view best, std::string_view) {
            std::string out = "bestmove ";
            out.append(best);
            attachCallback(out.c_str());
            g_searching.store(false);
        });
        attachCallback("info status=ready");
        return JNI_TRUE;
    } catch (const std::exception& error) {
        std::string message = "info string error: NNUE initialization failed: ";
        message += error.what();
        attachCallback(message.c_str());
        g_engine.reset();
        if (g_callback) {
            env->DeleteGlobalRef(g_callback);
            g_callback = nullptr;
        }
        return JNI_FALSE;
    }
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_jjchess_assistant_engine_PikafishNative_nativeSetPosition(
    JNIEnv* env, jobject, jstring fen) {
    std::lock_guard<std::mutex> lock(g_engine_mutex);
    if (!g_engine) return env->NewStringUTF("Engine is not initialized");
    const char* utf = env->GetStringUTFChars(fen, nullptr);
    if (!utf) return env->NewStringUTF("Could not read position FEN");
    try {
        g_engine->wait_for_search_finished();
        const auto error = g_engine->set_position(utf, {});
        env->ReleaseStringUTFChars(fen, utf);
        return error.has_value() ? env->NewStringUTF(error->what()) : nullptr;
    } catch (const std::exception& error) {
        env->ReleaseStringUTFChars(fen, utf);
        return env->NewStringUTF(error.what());
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_jjchess_assistant_engine_PikafishNative_nativeSetOptions(
    JNIEnv* env, jobject, jint multipv, jint threads, jint hashMb, jboolean uciShowWdl) {
    std::lock_guard<std::mutex> lock(g_engine_mutex);
    if (!g_engine) return;
    try {
        setEngineOption("MultiPV", std::to_string(multipv));
        setEngineOption("Threads", std::to_string(threads));
        setEngineOption("Hash", std::to_string(hashMb));
        setEngineOption("UCI_ShowWDL", uciShowWdl ? "true" : "false");
    } catch (const std::exception& error) {
        std::string message = "info string error: ";
        message += error.what();
        attachCallback(message.c_str());
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_jjchess_assistant_engine_PikafishNative_nativeStartSearch(
    JNIEnv*, jobject, jint movetimeMs, jint depth) {
    std::lock_guard<std::mutex> lock(g_engine_mutex);
    if (!g_engine) return;
    try {
        g_engine->wait_for_search_finished();
        Stockfish::Search::LimitsType limits;
        if (movetimeMs > 0) limits.movetime = movetimeMs;
        if (depth > 0) limits.depth = depth;
        g_searching.store(true);
        g_engine->go(limits);
    } catch (const std::exception& error) {
        g_searching.store(false);
        std::string message = "info string error: ";
        message += error.what();
        attachCallback(message.c_str());
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_jjchess_assistant_engine_PikafishNative_nativeStop(JNIEnv*, jobject) {
    if (g_engine) g_engine->stop();
}

extern "C" JNIEXPORT void JNICALL
Java_com_jjchess_assistant_engine_PikafishNative_nativeShutdown(JNIEnv* env, jobject) {
    std::lock_guard<std::mutex> lock(g_engine_mutex);
    if (g_engine) {
        g_engine->stop();
        g_engine->wait_for_search_finished();
        g_engine.reset();
    }
    if (g_callback) {
        env->DeleteGlobalRef(g_callback);
        g_callback = nullptr;
    }
}
