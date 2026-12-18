#include <jni.h>
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <vector>

#include "signalsmith-stretch/signalsmith-stretch.h"

namespace {

struct EngineHandle {
    signalsmith::stretch::SignalsmithStretch<float> stretch;
    int channels = 2;
    int sampleRate = 44100;
    std::vector<float> inPlanar;
    std::vector<float> outPlanar;
    std::vector<float*> inPtrs;
    std::vector<float*> outPtrs;
    int maxFrames = 0;

    void ensureCapacity(int frames) {
        if (frames <= maxFrames) return;
        const int nextCap = std::max(frames, maxFrames > 0 ? maxFrames * 2 : 4096);
        inPlanar.resize(static_cast<size_t>(channels) * nextCap, 0.0f);
        outPlanar.resize(static_cast<size_t>(channels) * nextCap, 0.0f);
        inPtrs.resize(channels);
        outPtrs.resize(channels);
        for (int c = 0; c < channels; ++c) {
            inPtrs[c] = inPlanar.data() + static_cast<size_t>(c) * nextCap;
            outPtrs[c] = outPlanar.data() + static_cast<size_t>(c) * nextCap;
        }
        maxFrames = nextCap;
    }

    void deinterleave(const float* src, int frames) {
        const int cCount = channels;
        if (cCount == 2) {
            float* l = inPtrs[0];
            float* r = inPtrs[1];
            for (int i = 0; i < frames; ++i) {
                const size_t base = static_cast<size_t>(i) * 2;
                l[i] = src[base];
                r[i] = src[base + 1];
            }
            return;
        }
        if (cCount == 1) {
            std::copy(src, src + frames, inPtrs[0]);
            return;
        }
        for (int i = 0; i < frames; ++i) {
            const size_t base = static_cast<size_t>(i) * cCount;
            for (int c = 0; c < cCount; ++c) {
                inPtrs[c][i] = src[base + c];
            }
        }
    }

    void interleave(float* dst, int frames) const {
        const int cCount = channels;
        if (cCount == 2) {
            const float* l = outPtrs[0];
            const float* r = outPtrs[1];
            for (int i = 0; i < frames; ++i) {
                const size_t base = static_cast<size_t>(i) * 2;
                dst[base] = l[i];
                dst[base + 1] = r[i];
            }
            return;
        }
        if (cCount == 1) {
            std::copy(outPtrs[0], outPtrs[0] + frames, dst);
            return;
        }
        for (int i = 0; i < frames; ++i) {
            const size_t base = static_cast<size_t>(i) * cCount;
            for (int c = 0; c < cCount; ++c) {
                dst[base + c] = outPtrs[c][i];
            }
        }
    }
};

inline EngineHandle* fromHandle(jlong handle) {
    return reinterpret_cast<EngineHandle*>(handle);
}

} // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_example_audio_SignalsmithNativeEngine_nativeCreate(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jint channels,
    jint sampleRate,
    jboolean highQuality
) {
    if (channels <= 0 || channels > 8 || sampleRate < 8000 || sampleRate > 192000) {
        return 0L;
    }
    auto* engine = new EngineHandle();
    engine->channels = channels;
    engine->sampleRate = sampleRate;
    const float sr = static_cast<float>(sampleRate);
    if (highQuality == JNI_TRUE) {
        // Studio preset: 120ms block, 30ms interval (4x Kaiser overlap)
        engine->stretch.presetDefault(channels, sr, false);
    } else {
        // Balanced real-time preset: 100ms block, 40ms interval, split computation
        engine->stretch.presetCheaper(channels, sr, true);
    }
    engine->ensureCapacity(8192);
    return reinterpret_cast<jlong>(engine);
}

JNIEXPORT void JNICALL
Java_com_example_audio_SignalsmithNativeEngine_nativeDestroy(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle
) {
    delete fromHandle(handle);
}

JNIEXPORT void JNICALL
Java_com_example_audio_SignalsmithNativeEngine_nativeReset(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle
) {
    auto* engine = fromHandle(handle);
    if (!engine) return;
    engine->stretch.reset();
}

JNIEXPORT void JNICALL
Java_com_example_audio_SignalsmithNativeEngine_nativeSetParams(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle,
    jfloat pitchFactor,
    jboolean preserveFormants,
    jfloat formantShiftSemitones,
    jfloat tonalityLimitHz
) {
    auto* engine = fromHandle(handle);
    if (!engine) return;
    const float safePitch = std::clamp(pitchFactor, 0.25f, 4.0f);
    const float safeFormantSt = std::clamp(formantShiftSemitones, -12.0f, 12.0f);
    const float formantMult = std::pow(2.0f, safeFormantSt / 12.0f);
    const float tonalityRatio = (tonalityLimitHz > 0.0f)
        ? std::clamp(tonalityLimitHz / static_cast<float>(engine->sampleRate), 0.02f, 0.5f)
        : 0.0f;
    engine->stretch.setTransposeFactor(safePitch, tonalityRatio);
    engine->stretch.setFormantFactor(formantMult, preserveFormants == JNI_TRUE);
}

JNIEXPORT jint JNICALL
Java_com_example_audio_SignalsmithNativeEngine_nativeGetInputLatency(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle
) {
    auto* engine = fromHandle(handle);
    return engine ? static_cast<jint>(engine->stretch.inputLatency()) : 0;
}

JNIEXPORT jint JNICALL
Java_com_example_audio_SignalsmithNativeEngine_nativeGetOutputLatency(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle
) {
    auto* engine = fromHandle(handle);
    return engine ? static_cast<jint>(engine->stretch.outputLatency()) : 0;
}

JNIEXPORT jint JNICALL
Java_com_example_audio_SignalsmithNativeEngine_nativeGetSeekLength(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong handle
) {
    auto* engine = fromHandle(handle);
    return engine ? static_cast<jint>(engine->stretch.seekLength()) : 0;
}

JNIEXPORT void JNICALL
Java_com_example_audio_SignalsmithNativeEngine_nativeSeekInterleaved(
    JNIEnv* env,
    jobject /*thiz*/,
    jlong handle,
    jfloatArray inputArray,
    jint inputFrames,
    jdouble playbackRate
) {
    auto* engine = fromHandle(handle);
    if (!engine || !inputArray || inputFrames <= 0) return;
    const jsize arrLen = env->GetArrayLength(inputArray);
    const jlong needed = static_cast<jlong>(inputFrames) * engine->channels;
    if (needed > arrLen) return;

    engine->ensureCapacity(inputFrames);
    jfloat* inBuf = env->GetFloatArrayElements(inputArray, nullptr);
    if (!inBuf) return;
    engine->deinterleave(inBuf, inputFrames);
    env->ReleaseFloatArrayElements(inputArray, inBuf, JNI_ABORT);

    engine->stretch.seek(engine->inPtrs.data(), inputFrames, playbackRate);
}

JNIEXPORT jboolean JNICALL
Java_com_example_audio_SignalsmithNativeEngine_nativeProcessInterleaved(
    JNIEnv* env,
    jobject /*thiz*/,
    jlong handle,
    jfloatArray inputArray,
    jint inputFrames,
    jfloatArray outputArray,
    jint outputFrames
) {
    auto* engine = fromHandle(handle);
    if (!engine || !outputArray || inputFrames < 0 || outputFrames <= 0) {
        return JNI_FALSE;
    }
    const int cCount = engine->channels;
    const jsize outLen = env->GetArrayLength(outputArray);
    if (static_cast<jlong>(outputFrames) * cCount > outLen) {
        return JNI_FALSE;
    }
    if (inputFrames > 0) {
        if (!inputArray) return JNI_FALSE;
        const jsize inLen = env->GetArrayLength(inputArray);
        if (static_cast<jlong>(inputFrames) * cCount > inLen) {
            return JNI_FALSE;
        }
    }

    engine->ensureCapacity(std::max(inputFrames, outputFrames));

    if (inputFrames > 0) {
        jfloat* inBuf = env->GetFloatArrayElements(inputArray, nullptr);
        if (!inBuf) return JNI_FALSE;
        engine->deinterleave(inBuf, inputFrames);
        env->ReleaseFloatArrayElements(inputArray, inBuf, JNI_ABORT);
    }

    engine->stretch.process(
        engine->inPtrs.data(),
        inputFrames,
        engine->outPtrs.data(),
        outputFrames
    );

    jfloat* outBuf = env->GetFloatArrayElements(outputArray, nullptr);
    if (!outBuf) return JNI_FALSE;
    engine->interleave(outBuf, outputFrames);
    env->ReleaseFloatArrayElements(outputArray, outBuf, 0);
    return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_audio_SignalsmithNativeEngine_nativeFlushInterleaved(
    JNIEnv* env,
    jobject /*thiz*/,
    jlong handle,
    jfloatArray outputArray,
    jint outputFrames,
    jfloat playbackRate
) {
    auto* engine = fromHandle(handle);
    if (!engine || !outputArray || outputFrames <= 0) {
        return JNI_FALSE;
    }
    const jsize outLen = env->GetArrayLength(outputArray);
    if (static_cast<jlong>(outputFrames) * engine->channels > outLen) {
        return JNI_FALSE;
    }

    engine->ensureCapacity(outputFrames);
    engine->stretch.flush(engine->outPtrs.data(), outputFrames, playbackRate);

    jfloat* outBuf = env->GetFloatArrayElements(outputArray, nullptr);
    if (!outBuf) return JNI_FALSE;
    engine->interleave(outBuf, outputFrames);
    env->ReleaseFloatArrayElements(outputArray, outBuf, 0);
    return JNI_TRUE;
}

} // extern "C"
