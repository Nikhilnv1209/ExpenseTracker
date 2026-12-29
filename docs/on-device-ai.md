# On-device AI: builds & toolchain guide

Everything here runs **fully offline on the phone**. No audio, SMS, or transaction
text leaves the device. This file documents what is needed to build/rebuild each
on-device component so nobody has to guess.

Components:
1. SMS parsing — LiteRT-LM + Qwen3.5-0.8B (Gradle-only)
2. Voice input (STT) — TinyASR Rust → ARM64 via JNI (Rust + NDK build-time)
3. Voice output (TTS) — Supertonic 3 int8 via sherpa-onnx (Gradle-only, prebuilt AAR)

---

## 1. SMS parsing — LiteRT-LM + Qwen3.5-0.8B

| Item | Value |
|---|---|
| Runtime | Google **LiteRT-LM** `com.google.ai.edge.litertlm:litertlm-android:0.21.0` |
| Declared in | `app/build.gradle.kts` (Kotlin/Android — no native build step) |
| Model | `Qwen3.5-0.8B_mixed48_h1024.litertlm` |
| Source | https://huggingface.co/litert-community/Qwen3.5-0.8B/resolve/main/Qwen3.5-0.8B_mixed48_h1024.litertlm |
| Size | 486,539,264 bytes (~464 MiB), mixed 4/8-bit |
| Downloaded | On demand from **Settings → Local Models** into `filesDir/models/` |
| Entry point | `ai/LocalLlmEngine.kt`, `ai/LocalModelStore.kt`, `sms/LocalSmsParser.kt` |

### Toolchain requirements
- Android Studio / Gradle only (JDK 17+, Android SDK 37). No NDK, Rust, or Python.
- The model is **not** bundled in the APK; the app downloads it itself.

### Behaviour notes
- JSON-schema constrained output, thinking disabled, GPU-first with CPU fallback.
- Unloads after 120 s idle.
- On model failure, regex fallback parses the SMS; valid model output is authoritative
  (`is_transaction: false` is final).
- Diagnostics are written locally to `filesDir/analytics.log` (`ai/LocalAnalyticsLog.kt`).

---

## 2. Voice input — TinyASR (Rust → ARM64)

Voice transcription runs **TinyASR** (`dkaraush/tinyasr`), a Rust speech-recognition
library with a C API. Android only ships the prebuilt ARM64 `.so`; Rust/NDK are
**build-time-only** tools needed if you change the native bridge or update TinyASR.

### What is committed vs. build-time-only

Committed to the repo (needed for every Gradle build / APK):

| Path | Purpose |
|---|---|
| `app/src/main/cpp/tinyasr_jni.cpp` | JNI bridge source (reference for rebuilds) |
| `app/src/main/jniLibs/arm64-v8a/libtinyasr_jni.so` | Prebuilt native lib (~7 MB) packaged in the APK |
| `app/src/main/assets/tinyasr/silero_vad.onnx.gz`, `tinylid.bin.gz` | Shared VAD + language ID (~6 MB in APK) |
| `app/src/main/assets/tts/supertonic/LICENSE` | License notice only |

Build-time-only (not needed for normal Gradle builds):

- Rust toolchain with `aarch64-linux-android` target
- Android NDK r27c (`aarch64-linux-android26-clang++`)
- TinyASR Rust source (`src/`, `include/`, `Cargo.toml`)

### Pinned versions used

| Tool | Version / coordinates |
|---|---|
| TinyASR | commit `8bdecc4d2bdd3eb53f3c7961372f8b102ea86dd0` (main, 2026-12-28) — https://github.com/dkaraush/tinyasr |
| Rust | stable with `rustup target add aarch64-linux-android` (built with rustc 1.87.0) |
| Android NDK | **r27c** (`android-ndk-r27c-darwin.zip`, ~836 MB) — not included in the Android SDK |
| C++ compiler | `aarch64-linux-android26-clang++` from NDK r27c (API 26 = app `minSdk`) |
| JDK / Gradle | JDK 17+, Gradle 9.3.1 wrapper, AGP 9.1.1 (see `gradle/libs.versions.toml`) |

### Rebuild steps

```bash
# 1. NDK (macOS example; use linux/windows zip on other hosts)
mkdir -p /tmp/ndk && cd /tmp/ndk
curl -L https://dl.google.com/android/repository/android-ndk-r27c-darwin.zip -o ndk.zip
unzip -q ndk.zip

# 2. TinyASR source at the pinned commit
git clone https://github.com/dkaraush/tinyasr /tmp/tinyasr-src
git -C /tmp/tinyasr-src checkout 8bdecc4d2bdd3eb53f3c7961372f8b102ea86dd0

# 3. Rust target
rustup target add aarch64-linux-android

# 4. Build TinyASR static library (ARM64, C API)
cd /tmp/tinyasr-src
export NDK=/tmp/ndk/android-ndk-r27c
export TOOLCHAIN=$NDK/toolchains/llvm/prebuilt/darwin-x86_64/bin
export PATH=$TOOLCHAIN:$PATH
export CC_aarch64_linux_android=aarch64-linux-android26-clang
export AR_aarch64_linux_android=llvm-ar
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER=aarch64-linux-android26-clang
cargo build --release --target aarch64-linux-android --features c-api
# -> target/aarch64-linux-android/release/libtinyasr.a

# 5. Build the JNI wrapper (run from the ExpenseTracker repo root)
aarch64-linux-android26-clang++ -shared -fPIC -O2 -std=c++17 \
  -I/tmp/tinyasr-src/include \
  app/src/main/cpp/tinyasr_jni.cpp \
  /tmp/tinyasr-src/target/aarch64-linux-android/release/libtinyasr.a \
  -o app/src/main/jniLibs/arm64-v8a/libtinyasr_jni.so \
  -static-libstdc++ -lm -llog

# 6. Build the APK
./gradlew :app:assembleRelease
```

Only steps 1–5 are needed again when:
- `app/src/main/cpp/tinyasr_jni.cpp` changes,
- TinyASR is updated,
- the NDK/Rust toolchain changes.

Everything else is a normal `./gradlew :app:assembleRelease`.

### Model files (downloaded on demand)

TinyASR language packs are no longer inside the APK. **Settings → Local Models**
(`ai/VoiceModelStore.kt`) downloads them individually or with **Download all**:

| File | Download URL | Download bytes | Extracted bytes | SHA-256 (source `.gz`) |
|---|---|---:|---:|---|
| `en-es-it-pt.tzf` | `https://raw.githubusercontent.com/dkaraush/tinyasr/8bdecc4d2bdd3eb53f3c7961372f8b102ea86dd0/models/en-es-it-pt.tzf.gz` | 32,201,841 | 36,923,569 | `7f2dcfcf16abd076769291aff538afa48ae08697c1ec69b90c7b9896f28b2e20` |
| `hi-mr-ur.tzf` | `https://raw.githubusercontent.com/dkaraush/tinyasr/8bdecc4d2bdd3eb53f3c7961372f8b102ea86dd0/models/hi-mr-ur.tzf.gz` | 31,845,599 | 42,916,681 | `5f537351717b1770462a9d5b5c073e02a8f861b7610afcf517f7b7127cff3840` |

The `.gz` downloads are extracted to `filesDir/tinyasr/<pack>.tzf`.
Shared VAD/language-ID files stay tiny and bundled in `assets/tinyasr/`:

| Asset | Bytes | SHA-256 | Role |
|---|---:|---|---|
| `silero_vad.onnx.gz` | 1,936,861 | `4f4fd094f7d05a852d037c5c190c91fd2c0b87047f4f788da63ad7322e7fbc13` | Silero VAD (v5/v6) |
| `tinylid.bin.gz` | 3,878,012 | `3c5a84e8ef21c8245f07a9fe1f3ea2c0bf1366b2a2db7ecc26668d491ecf8e79` | Language ID (78 languages) |

> **Important: `.gz` is decompressed by Android at build time.**
> The source files live as `*.gz` in `assets/tinyasr/`, but AAPT automatically
> decompresses them inside the APK (`assets/tinyasr/en-es-it-pt.tzf`,
> `assets/tinyasr/silero_vad.onnx`, …). Kotlin code must open them **without**
> the `.gz` suffix (see `voice/TinyAsrEngine.kt`). If you replace them, keep the
> `*.gz` names in the source tree.

`libtinyasr_jni.so` SHA-256 (current build):
`5d25dfd50016de2a1f637ff61a024a4c3b255825612fa1a50c01277bdde090a3`

### Runtime pipeline

| File | Role |
|---|---|
| `voice/TinyAsrNative.kt` | JNI declarations (`System.loadLibrary("tinyasr_jni")`) |
| `voice/TinyAsrEngine.kt` | One-time extraction of TinyASR assets from `assets/tinyasr/` to `filesDir/tinyasr/` |
| `voice/TinyAsrRecorder.kt` | `AudioRecord` (`VOICE_RECOGNITION`, 16 kHz, mono, PCM16) → 100 ms float chunks |
| `voice/TinyAsrStream.kt` | Single-thread worker: 2 s buffer → language detect → session push → JSON events → `commit`/`partial` text |
| `ui/feature/agent/AgentChatScreen.kt` | Mic button, RECORD_AUDIO permission, live text in the composer, final text inserted on stop |

Flow:

1. **Start** — `TinyAsrStream.start()` loads `tinylid` + VAD; recorder starts streaming
   100 ms chunks (all native work happens on a single worker thread, pinned to big
   cores, `tinyasr_set_threads(..., 2)`).
2. **First ~2 s buffered** — then `tinylid_detect("en,hi")`. If the top pick is `en`
   with confidence **< 0.55**, the Hindi pack is chosen instead: mixed/Hinglish
   speech often scores low for both languages, and the `hi-mr-ur` pack also
   recognizes English words. Confident English uses `en-es-it-pt`.
3. **Streaming** — session created via `tinyasr_session_new(models, lang)` with
   context biasing (finance/merchant terms). Buffered audio is replayed, then every
   chunk is pushed. Events (`commit`, `partial`, `replace`, `eou`) update the
   composer live.
4. **Stop** — short recordings (<2 s) still initialize from the buffer and are
   transcribed; then `tinyasr_session_finish`, native objects freed
   (`nativeSessionFree` → `nativeFree` → `nativeFreeLid`), final text appended to
   the input box.
5. **Cancel / dispose** — recorder stopped, worker frees all native resources.

### Licensing note

TinyASR's library and model files are **GPL-3.0-or-later**. Distributing the app
with this native library/models carries the usual GPL source-availability
obligations for the combined work. The model files were trained on YODAS v3
(CC BY 3.0) and use Silero VAD (MIT). See the TinyASR repository `LICENSE`.

### Scratch directories used during development (not in repo)

- `/tmp/ndk/android-ndk-r27c` — NDK extract
- `/tmp/tinyasr-src` — TinyASR sources + `target/aarch64-linux-android/release/libtinyasr.a`

---

## 3. Text-to-speech — Supertonic 3 int8 via sherpa-onnx

Agent replies can be read aloud on-device with no network. No Rust/NDK step is
needed for TTS: sherpa-onnx ships a prebuilt Android AAR and the model assets are
bundled in the APK.

| Item | Value |
|---|---|
| Runtime | **sherpa-onnx 2.0.4** Android AAR, committed at `app/libs/sherpa-onnx-2.0.4.aar` (~55 MB; APK keeps arm64-v8a libs only) |
| Gradle | `implementation(files("libs/sherpa-onnx-2.0.4.aar"))` in `app/build.gradle.kts` |
| Model | **Supertonic 3 int8** (99M params, 31 languages incl. English + Hindi, 44.1 kHz) |
| Source | https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/sherpa-onnx-supertonic-3-tts-int8-2026-05-11.tar.bz2 |
| Bundled assets | `app/src/main/assets/tts/supertonic/LICENSE` only (~1 KB) |
| Download | **Settings → Local Models → Speech output · Supertonic 3** (or **Download all**); URL: `https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/sherpa-onnx-supertonic-3-tts-int8-2026-05-11.tar.bz2` (128,774,318 bytes) |
| Extraction | `VoiceModelStore.kt` — `commons-compress` (`org.apache.commons:commons-compress:1.27.1`) BZip2 + Tar → `filesDir/tts/supertonic/` |
| Code | `tts/LocalTts.kt`, speaker button on assistant messages in `AgentChatScreen.kt` |

### Supertonic 3 files (extracted on download)

| File | Bytes | SHA-256 |
|---|---:|---|
| `text_encoder.int8.onnx` | 36,416,150 | `c7befd5ea8c3119769e8a6c1486c4edc6a3bc8365c67621c881bbb774b9902ff` |
| `vector_estimator.int8.onnx` | 78,400,833 | `20cd86fa5c6effedfda0e7cffe5b0569ca401c440a0c3a1d72bf39286c0db3fd` |
| `vocoder.int8.onnx` | 25,991,073 | `e923d60f53f95eb1ce235f1dc33ec56d9c057823c96fa6f8acf98f32b0da6152` |
| `duration_predictor.int8.onnx` | 3,700,147 | `c3eb91414d5ff8a7a239b7fe9e34e7e2bf8a8140d8375ffb14718b1c639325db` |
| `voice.bin` | 517,168 | `67d5209b0ee8ce6c74105ffbe12fe6a7628aea3b4ba2fcb308a4a67938a93ce8` |
| `tts.json` | 8,253 | `42078d3aef1cd43ab43021f3c54f47d2d75ceb4e75f627f118890128b06a0d09` |
| `unicode_indexer.bin` | 262,144 | `8402ca48e5189a8950138580b0fff64db6f072f24ac07cd54ba8b2fbb9883b30` |

AAR SHA-256: `1a0408dd0b315e20c2f7a340476c56e5581e923f44e0dc38e9f7750640905efc`
(sherpa-onnx 2.0.4 **static-link** AAR, single arm64 `libsherpa-onnx-jni.so`, ~40 MB AAR).

### Rebuild

No native build step — Gradle fetches `commons-compress`; replace the AAR or URLs in
`VoiceModelStore.kt` if updating models, then:

```bash
./gradlew :app:assembleRelease
```

The release APK is ~81 MB; models (~649 MB total incl. Qwen3.5 464 MB) download on demand.

### Runtime pipeline

1. **Settings → Local Models** shows `Download all` + individual cards for
   Qwen3.5, Voice input English, Voice input Hindi, Speech output.
2. Voice models are downloaded resumably (`.part` files in `filesDir/voice_downloads/`),
   verified by size, and extracted:
   - TinyASR packs: gzip → `filesDir/tinyasr/*.tzf`
   - Supertonic: bzip2 tar → 7 files in `filesDir/tts/supertonic/`
3. Speaker icon under an assistant reply starts `LocalTts.speak()` on a single worker thread;
   if files are missing it shows a toast pointing to Local Models.
4. Creates `OfflineTts` (sherpa-onnx) with `OfflineTtsSupertonicModelConfig` and
   `numThreads = 2`, CPU provider. Model stays loaded for the screen lifetime.
5. Language: Devanagari text → `hi`; otherwise `en`; markdown symbols stripped.
6. `generateWithConfig` produces mono float PCM → streamed through `AudioTrack`
   (CONTENT_TYPE_SPEECH). Tap speaker again to stop.
7. `LocalTts.release()` on screen dispose stops playback and frees the native model.

### Licensing note

Supertonic 3 model is **OpenRAIL-M** (code MIT); voice/ONNX package includes its
`LICENSE` in `assets/tts/supertonic/LICENSE`. sherpa-onnx is Apache-2.0.
