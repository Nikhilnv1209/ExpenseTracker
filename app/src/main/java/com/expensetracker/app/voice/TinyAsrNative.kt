package com.expensetracker.app.voice

/** JNI bridge to TinyASR's Rust library, compiled for arm64-v8a. */
object TinyAsrNative {
    init {
        System.loadLibrary("tinyasr_jni")
    }

    external fun nativeLoad(asrPath: String, vadPath: String): Long
    external fun nativeFree(ptr: Long)

    external fun nativeLoadLid(lidPath: String, vadPath: String): Long
    external fun nativeFreeLid(ptr: Long)
    external fun nativeDetectLanguage(ptr: Long, pcm: FloatArray, candidates: String): String

    external fun nativeSessionNew(modelsPtr: Long, lang: String): Long
    external fun nativeSessionContext(sessionPtr: Long)
    external fun nativeSessionPush(sessionPtr: Long, pcm: FloatArray): String
    external fun nativeSessionFinish(sessionPtr: Long): String
    external fun nativeSessionFree(sessionPtr: Long)
}
