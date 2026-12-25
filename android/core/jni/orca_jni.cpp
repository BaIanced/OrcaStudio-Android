// JNI entry points for app.orcaandroid.core.OrcaNative.
//
// Besides init/slice/cancel, all engine functions go through call(method, argsJson): one generic
// entry point keeps the JNI surface small. Every call returns a JSON string; failures are
// reported as {"error": "..."} instead of Java exceptions so the Kotlin side has a single result path.

#include <jni.h>

#include <memory>
#include <mutex>
#include <stdexcept>

#include "EngineCalls.hpp"
#include "OrcaEngine.hpp"

using orca::json;
using orca::OrcaEngine;

namespace {

std::string to_string(JNIEnv *env, jstring s)
{
    if (s == nullptr)
        return {};
    const char *chars = env->GetStringUTFChars(s, nullptr);
    if (chars == nullptr) // out of memory (an OutOfMemoryError is pending)
        return {};
    std::string out(chars);
    env->ReleaseStringUTFChars(s, chars);
    return out;
}

jstring to_jstring(JNIEnv *env, const json &j)
{
    // Invalid UTF-8 (e.g. from a mis-encoded file name) must not abort the dump.
    return env->NewStringUTF(j.dump(-1, ' ', false, json::error_handler_t::replace).c_str());
}

template<class Fn> jstring guarded(JNIEnv *env, Fn &&fn)
{
    try {
        return to_jstring(env, fn());
    } catch (const std::exception &ex) {
        return to_jstring(env, json{{"error", ex.what()}});
    } catch (...) {
        return to_jstring(env, json{{"error", "Unknown native error"}});
    }
}

// This thread's JNIEnv; null: it could not be attached. A native thread (a TBB worker) stays attached until it ends.
JNIEnv *thread_env(JavaVM *vm)
{
    JNIEnv *env = nullptr;
    if (vm->GetEnv(reinterpret_cast<void **>(&env), JNI_VERSION_1_6) == JNI_OK)
        return env;
    if (vm->AttachCurrentThreadAsDaemon(&env, nullptr) != JNI_OK)
        return nullptr;
    struct Detach
    {
        JavaVM *vm = nullptr;
        ~Detach() { if (vm != nullptr) vm->DetachCurrentThread(); }
    };
    thread_local Detach detach;
    detach.vm = vm;
    return env;
}

// Forwards progress to a Kotlin ProgressListener. libslic3r also reports from TBB worker
// threads (each layer of the G-code), so the listener is called one thread at a time.
orca::ProgressFn progress_forwarder(JNIEnv *env, jobject listener)
{
    jclass    cls         = env->GetObjectClass(listener);
    jmethodID on_progress = env->GetMethodID(cls, "onProgress", "(ILjava/lang/String;)V");
    env->DeleteLocalRef(cls);
    // A renamed Kotlin method fails here, inside guarded(), not at the first progress update.
    if (on_progress == nullptr) {
        env->ExceptionClear();
        throw std::runtime_error("ProgressListener.onProgress(Int, String) not found");
    }
    JavaVM *vm = nullptr;
    env->GetJavaVM(&vm);
    // Global: a local reference only works on the calling thread.
    const std::shared_ptr<_jobject> target(env->NewGlobalRef(listener), [vm](jobject ref) {
        if (JNIEnv *env = thread_env(vm))
            env->DeleteGlobalRef(ref);
    });
    return [vm, target, on_progress, mutex = std::make_shared<std::mutex>()](int percent, const std::string &text) {
        JNIEnv *env = thread_env(vm);
        if (env == nullptr)
            return;
        std::lock_guard<std::mutex> lock(*mutex);
        jstring jtext = env->NewStringUTF(text.c_str());
        env->CallVoidMethod(target.get(), on_progress, jint(percent), jtext);
        env->DeleteLocalRef(jtext);
        if (env->ExceptionCheck())
            env->ExceptionClear();
    };
}

} // namespace

extern "C" {

JNIEXPORT jstring JNICALL Java_app_orcaandroid_core_OrcaNative_init(JNIEnv *env, jobject, jstring resources_dir, jstring data_dir,
                                                                    jstring cache_dir)
{
    return guarded(env, [&] {
        OrcaEngine::instance().init(to_string(env, resources_dir), to_string(env, data_dir), to_string(env, cache_dir));
        return json{{"ok", true}};
    });
}

JNIEXPORT jstring JNICALL Java_app_orcaandroid_core_OrcaNative_call(JNIEnv *env, jobject, jstring method, jstring args)
{
    return guarded(env, [&] {
        const std::string args_str = to_string(env, args);
        return orca::dispatch(OrcaEngine::instance(), to_string(env, method), args_str.empty() ? json::object() : json::parse(args_str));
    });
}

JNIEXPORT jstring JNICALL Java_app_orcaandroid_core_OrcaNative_slice(JNIEnv *env, jobject, jint plate, jstring gcode_out,
                                                                     jstring preview_dir, jobject listener)
{
    return guarded(env, [&] {
        return OrcaEngine::instance().slice(plate, to_string(env, gcode_out), to_string(env, preview_dir), progress_forwarder(env, listener));
    });
}

JNIEXPORT jstring JNICALL Java_app_orcaandroid_core_OrcaNative_viewGcode(JNIEnv *env, jobject, jstring gcode, jstring preview_dir,
                                                                         jobject listener)
{
    return guarded(env, [&] {
        return OrcaEngine::instance().view_gcode(to_string(env, gcode), to_string(env, preview_dir), progress_forwarder(env, listener));
    });
}

JNIEXPORT void JNICALL Java_app_orcaandroid_core_OrcaNative_cancel(JNIEnv *, jobject)
{
    OrcaEngine::instance().cancel();
}

} // extern "C"
