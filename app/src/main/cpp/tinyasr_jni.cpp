#include <jni.h>
#include <cstdio>
#include <cstring>
#include <cstdint>
#include <string>
#include <vector>
#include <fstream>
#include <sched.h>
#include "tinyasr.h"
#include "tinylid.h"

static bool read_file(const char* path, std::vector<uint8_t>& out) {
    std::ifstream in(path, std::ios::binary | std::ios::ate);
    if (!in) return false;
    std::streamsize n = in.tellg();
    if (n <= 0) return false;
    in.seekg(0);
    out.resize((size_t)n);
    return (bool)in.read((char*)out.data(), n);
}

static int pin_to_big_cores() {
    int cap[CPU_SETSIZE], n = 0, max = 0, big = 0;
    for (; n < CPU_SETSIZE; n++) {
        char path[96];
        snprintf(path, sizeof path, "/sys/devices/system/cpu/cpu%d/cpu_capacity", n);
        FILE* f = fopen(path, "r");
        if (f == NULL) break;
        if (fscanf(f, "%d", &cap[n]) != 1) cap[n] = 0;
        fclose(f);
        if (cap[n] > max) max = cap[n];
    }
    cpu_set_t set;
    CPU_ZERO(&set);
    for (int i = 0; i < n; i++) {
        if (max > 0 && cap[i] * 10 >= max * 9) {
            CPU_SET(i, &set);
            big++;
        }
    }
    if (big > 0) sched_setaffinity(0, sizeof set, &set);
    return big > 0 ? (big > 4 ? 4 : big) : 1;
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_expensetracker_app_voice_TinyAsrNative_nativeLoad(JNIEnv* env, jobject, jstring asrPath, jstring vadPath) {
    const char* asr = env->GetStringUTFChars(asrPath, nullptr);
    const char* vad = env->GetStringUTFChars(vadPath, nullptr);
    int threads = pin_to_big_cores();
    char err[512] = {0};
    tinyasr_models* m = tinyasr_load_file(asr, vad, err, sizeof err);
    if (m != nullptr) tinyasr_set_threads(m, threads);
    env->ReleaseStringUTFChars(asrPath, asr);
    env->ReleaseStringUTFChars(vadPath, vad);
    return (jlong)(intptr_t)m;
}

extern "C" JNIEXPORT void JNICALL
Java_com_expensetracker_app_voice_TinyAsrNative_nativeFree(JNIEnv*, jobject, jlong ptr) {
    if (ptr != 0) tinyasr_free((tinyasr_models*)(intptr_t)ptr);
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_expensetracker_app_voice_TinyAsrNative_nativeLoadLid(JNIEnv* env, jobject, jstring lidPath, jstring vadPath) {
    const char* lidPathStr = env->GetStringUTFChars(lidPath, nullptr);
    const char* vadPathStr = env->GetStringUTFChars(vadPath, nullptr);
    std::vector<uint8_t> lidBytes, vadBytes;
    TinylidModel* lid = nullptr;
    if (read_file(lidPathStr, lidBytes)) {
        lid = tinylid_load(lidBytes.data(), lidBytes.size());
        if (lid != nullptr && read_file(vadPathStr, vadBytes)) {
            tinylid_set_vad(lid, vadBytes.data(), vadBytes.size());
        }
    }
    int threads = pin_to_big_cores();
    if (lid != nullptr) tinylid_set_threads(lid, threads);
    env->ReleaseStringUTFChars(lidPath, lidPathStr);
    env->ReleaseStringUTFChars(vadPath, vadPathStr);
    return (jlong)(intptr_t)lid;
}

extern "C" JNIEXPORT void JNICALL
Java_com_expensetracker_app_voice_TinyAsrNative_nativeFreeLid(JNIEnv*, jobject, jlong ptr) {
    if (ptr != 0) tinylid_free((TinylidModel*)(intptr_t)ptr);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_expensetracker_app_voice_TinyAsrNative_nativeDetectLanguage(JNIEnv* env, jobject, jlong ptr,
        jfloatArray pcm, jstring candidates) {
    if (ptr == 0 || pcm == nullptr) return env->NewStringUTF("en");
    const char* cand = env->GetStringUTFChars(candidates, nullptr);
    jsize len = env->GetArrayLength(pcm);
    jfloat* data = env->GetFloatArrayElements(pcm, nullptr);
    char lang[32] = {0};
    float p = 0.0f;
    tinylid_detect((TinylidModel*)(intptr_t)ptr, (const float*)data, (size_t)len, cand, lang, sizeof lang, &p);
    env->ReleaseFloatArrayElements(pcm, data, JNI_ABORT);
    env->ReleaseStringUTFChars(candidates, cand);
    char result[64];
    snprintf(result, sizeof result, "%s|%.4f", lang[0] ? lang : "en", p);
    return env->NewStringUTF(result);
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_expensetracker_app_voice_TinyAsrNative_nativeSessionNew(JNIEnv* env, jobject, jlong ptr, jstring lang) {
    if (ptr == 0) return 0;
    const char* langStr = env->GetStringUTFChars(lang, nullptr);
    char err[512] = {0};
    tinyasr_session* s = tinyasr_session_new((tinyasr_models*)(intptr_t)ptr, langStr, nullptr, 0, 0, err, sizeof err);
    env->ReleaseStringUTFChars(lang, langStr);
    return (jlong)(intptr_t)s;
}

extern "C" JNIEXPORT void JNICALL
Java_com_expensetracker_app_voice_TinyAsrNative_nativeSessionContext(JNIEnv*, jobject, jlong ptr) {
    if (ptr == 0) return;
    tinyasr_session_set_context((tinyasr_session*)(intptr_t)ptr,
        "Expense tracker voice command",
        "rupees UPI groceries food rent fuel petrol recharge electricity medicine salary paid spent received Swiggy Zomato Blinkit Zepto DMart Amazon Flipkart",
        nullptr, 1.5f);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_expensetracker_app_voice_TinyAsrNative_nativeSessionPush(JNIEnv* env, jobject, jlong ptr, jfloatArray pcm) {
    if (ptr == 0 || pcm == nullptr) return env->NewStringUTF("");
    jsize len = env->GetArrayLength(pcm);
    jfloat* data = env->GetFloatArrayElements(pcm, nullptr);
    const char* out = tinyasr_session_push((tinyasr_session*)(intptr_t)ptr, (const float*)data, (size_t)len);
    env->ReleaseFloatArrayElements(pcm, data, JNI_ABORT);
    return env->NewStringUTF(out != nullptr ? out : "");
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_expensetracker_app_voice_TinyAsrNative_nativeSessionFinish(JNIEnv* env, jobject, jlong ptr) {
    if (ptr == 0) return env->NewStringUTF("");
    const char* out = tinyasr_session_finish((tinyasr_session*)(intptr_t)ptr);
    return env->NewStringUTF(out != nullptr ? out : "");
}

extern "C" JNIEXPORT void JNICALL
Java_com_expensetracker_app_voice_TinyAsrNative_nativeSessionFree(JNIEnv*, jobject, jlong ptr) {
    if (ptr != 0) tinyasr_session_free((tinyasr_session*)(intptr_t)ptr);
}
