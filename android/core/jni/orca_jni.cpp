// JNI entry points for app.orcaandroid.core.OrcaNative.
//
// Besides init/slice/cancel, all engine functions go through call(method, argsJson): one generic
// entry point keeps the JNI surface small. Every call returns a JSON string; failures are
// reported as {"error": "..."} instead of Java exceptions so the Kotlin side has a single result path.

#include <jni.h>

#include <chrono>
#include <condition_variable>
#include <memory>
#include <mutex>
#include <optional>
#include <stdexcept>
#include <thread>

#include "EngineCalls.hpp"
#include "FindAgain.hpp"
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
    } catch (const orca::findagain::Gone &ex) {
        return to_jstring(env, json{{"error", ex.what()}, {"gone", true}});
    } catch (const std::exception &ex) {
        return to_jstring(env, json{{"error", ex.what()}});
    } catch (...) {
        return to_jstring(env, json{{"error", "Unknown native error"}});
    }
}

// Every report redraws the status, and a small plate writes hundreds of layers a second: the pause between two reports
// from worker threads.
constexpr std::chrono::milliseconds WORKER_PROGRESS_INTERVAL{250};

// Forwards progress to a Kotlin ProgressListener, one call at a time. libslic3r also reports from TBB worker threads
// (each layer of the G-code). Those are never attached to the JVM and never wait for the UI: they only leave their
// latest report here, and a thread of its own passes it on.
class ProgressForwarder
{
public:
    // Only for use within the native call that got `env` and `listener`.
    ProgressForwarder(JNIEnv *env, jobject listener) : m_env(env), m_caller(std::this_thread::get_id())
    {
        jclass cls    = env->GetObjectClass(listener);
        m_on_progress = env->GetMethodID(cls, "onProgress", "(ILjava/lang/String;)V");
        env->DeleteLocalRef(cls);
        // A renamed Kotlin method fails here, inside guarded(), not at the first progress update.
        if (m_on_progress == nullptr) {
            env->ExceptionClear();
            throw std::runtime_error("ProgressListener.onProgress(Int, String) not found");
        }
        env->GetJavaVM(&m_vm);
        m_listener = env->NewGlobalRef(listener); // a local reference only works on the calling thread
        try {
            m_thread = std::thread([this] { run(); });
        } catch (...) {
            env->DeleteGlobalRef(m_listener);
            throw;
        }
    }

    ~ProgressForwarder()
    {
        {
            std::lock_guard<std::mutex> lock(m_mutex);
            m_stop = true;
        }
        m_wake.notify_one();
        m_thread.join();
        m_env->DeleteGlobalRef(m_listener);
    }

    ProgressForwarder(const ProgressForwarder &)            = delete;
    ProgressForwarder &operator=(const ProgressForwarder &) = delete;

    void report(int percent, const std::string &text)
    {
        if (std::this_thread::get_id() == m_caller) {
            std::lock_guard<std::mutex> deliver(m_deliver);
            {
                // Older than this report: passed on later it would replace a newer status.
                std::lock_guard<std::mutex> lock(m_mutex);
                m_pending.reset();
            }
            call(m_env, percent, text);
        } else {
            {
                std::lock_guard<std::mutex> lock(m_mutex);
                m_pending.emplace(percent, text);
            }
            m_wake.notify_one();
        }
    }

private:
    void run()
    {
        JNIEnv          *env = nullptr;
        JavaVMAttachArgs args{JNI_VERSION_1_6, "slice-progress", nullptr};
        if (m_vm->AttachCurrentThread(&env, &args) != JNI_OK)
            return;
        std::unique_lock<std::mutex> lock(m_mutex);
        while (true) {
            m_wake.wait(lock, [this] { return m_stop || m_pending; });
            if (m_stop)
                break;
            lock.unlock();
            {
                std::lock_guard<std::mutex>                deliver(m_deliver); // always before m_mutex
                std::optional<std::pair<int, std::string>> next;
                {
                    std::lock_guard<std::mutex> take(m_mutex);
                    next.swap(m_pending);
                }
                if (next)
                    call(env, next->first, next->second);
            }
            lock.lock();
            m_wake.wait_for(lock, WORKER_PROGRESS_INTERVAL, [this] { return m_stop; });
        }
        lock.unlock();
        m_vm->DetachCurrentThread();
    }

    void call(JNIEnv *env, int percent, const std::string &text)
    {
        jstring jtext = env->NewStringUTF(text.c_str());
        env->CallVoidMethod(m_listener, m_on_progress, jint(percent), jtext);
        env->DeleteLocalRef(jtext);
        if (env->ExceptionCheck())
            env->ExceptionClear();
    }

    JNIEnv               *m_env;
    const std::thread::id m_caller;
    JavaVM               *m_vm          = nullptr;
    jobject               m_listener    = nullptr;
    jmethodID             m_on_progress = nullptr;

    std::mutex                                 m_deliver; // held while the listener runs
    std::mutex                                 m_mutex;   // guards the members below, held only briefly
    std::condition_variable                    m_wake;
    std::optional<std::pair<int, std::string>> m_pending; // the latest report from a worker thread
    bool                                       m_stop = false;

    std::thread m_thread; // last: it uses all of the above
};

orca::ProgressFn progress_forwarder(JNIEnv *env, jobject listener)
{
    return [forwarder = std::make_shared<ProgressForwarder>(env, listener)](int percent, const std::string &text) { forwarder->report(percent, text); };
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
