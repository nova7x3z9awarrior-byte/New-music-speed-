#include <jni.h>
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <memory>
#include <vector>

#include "signalsmith-stretch/signalsmith-stretch.h"

namespace {

constexpr int QUALITY_BALANCED = 0;
constexpr int QUALITY_HIGH_PRECISION = 1;

struct SignalsmithEngine {
    signalsmith::stretch::SignalsmithStretch<float> stretch;
    int sampleRate = 44100;
    int channels = 2;
    int qualityMode = QUALITY_BALANCED;
    bool preserveFormants = true;
    float currentSemitones = 0.0f;
    bool currentFormants = false;
    bool primed = false;

    // Planar staging buffer: stagingIn[c * stagingCap + frame]
    std::vector<float> stagingIn;
    int stagingCap = 0;
    int stagingFrames = 0;

    // Planar scratch output buffer: chunkOut[c * chunkOutCap + frame]
    std::vector<float> chunkOut;
    int chunkOutCap = 0;

    std::vector<float*> inPtrs;
    std::vector<float*> outPtrs;

    double inputFracAccum = 0.0;

    void ensureStagingCapacity(int neededFrames) {
        if (neededFrames <= stagingCap) return;
        int newCap = std::max(neededFrames, std::max(16384, stagingCap * 2));
        std::vector<float> next(static_cast<size_t>(newCap) * static_cast<size_t>(channels), 0.0f);
        if (stagingFrames > 0) {
            for (int c = 0; c < channels; ++c) {
                std::memcpy(
                    next.data() + static_cast<size_t>(c) * newCap,
                    stagingIn.data() + static_cast<size_t>(c) * stagingCap,
                    static_cast<size_t>(stagingFrames) * sizeof(float)
                );
            }
        }
        stagingIn.swap(next);
        stagingCap = newCap;
        refreshInPtrs();
    }

    void ensureChunkOutCapacity(int neededFrames) {
        if (neededFrames <= chunkOutCap) return;
        int newCap = std::max(neededFrames, std::max(8192, chunkOutCap * 2));
        chunkOut.assign(static_cast<size_t>(newCap) * static_cast<size_t>(channels), 0.0f);
        chunkOutCap = newCap;
        refreshOutPtrs();
    }

    void refreshInPtrs() {
        inPtrs.resize(static_cast<size_t>(channels));
        for (int c = 0; c < channels; ++c) {
            inPtrs[c] = stagingIn.data() + static_cast<size_t>(c) * stagingCap;
        }
    }

    void refreshOutPtrs() {
        outPtrs.resize(static_cast<size_t>(channels));
        for (int c = 0; c < channels; ++c) {
            outPtrs[c] = chunkOut.data() + static_cast<size_t>(c) * chunkOutCap;
        }
    }

    void consumeStagingPrefix(int count) {
        if (count <= 0) return;
        if (count >= stagingFrames) {
            stagingFrames = 0;
            return;
        }
        int rem = stagingFrames - count;
        for (int c = 0; c < channels; ++c) {
            float* chPtr = stagingIn.data() + static_cast<size_t>(c) * stagingCap;
            std::memmove(chPtr, chPtr + count, static_cast<size_t>(rem) * sizeof(float));
        }
        stagingFrames = rem;
    }

    void configure(int sr, int ch, int qMode) {
        sampleRate = std::clamp(sr, 8000, 384000);
        channels = std::clamp(ch, 1, 8);
        qualityMode = (qMode == QUALITY_HIGH_PRECISION) ? QUALITY_HIGH_PRECISION : QUALITY_BALANCED;

        if (qualityMode == QUALITY_HIGH_PRECISION) {
            // 5x Kaiser overlap (~120ms block, ~24ms interval): tighter transient lock and harmonic resolution
            int block = std::max(256, static_cast<int>(sampleRate * 0.12));
            int interval = std::max(64, static_cast<int>(sampleRate * 0.024));
            stretch.configure(channels, block, interval, false);
        } else {
            // Flagship smooth Signalsmith preset (~120ms block, ~30ms interval, 4x overlap) - never presetCheaper
            stretch.presetDefault(channels, static_cast<float>(sampleRate), false);
        }

        int maxSeek = stretch.outputSeekLength(2.0f);
        ensureStagingCapacity(std::max(32768, maxSeek * 2 + 8192));
        ensureChunkOutCapacity(std::max(8192, stretch.intervalSamples() * 8));

        currentSemitones = 999.0f; // force parameter push
        currentFormants = false;
        setParameters(0.0f, preserveFormants);
        reset();
    }

    void reset() {
        stretch.reset();
        stagingFrames = 0;
        inputFracAccum = 0.0;
        primed = false;
    }

    void setParameters(float semitones, bool formants) {
        float clampedSemi = std::clamp(semitones, -12.0f, 12.0f);
        if (std::abs(clampedSemi - currentSemitones) < 1e-4f && formants == currentFormants) {
            return;
        }
        currentSemitones = clampedSemi;
        currentFormants = formants;

        if (std::abs(clampedSemi) < 0.005f) {
            stretch.setTransposeSemitones(0.0f, 0.0f);
            stretch.setFormantSemitones(0.0f, false);
        } else {
            float tonalityLimit = std::min(0.45f, 8000.0f / static_cast<float>(sampleRate));
            stretch.setTransposeSemitones(clampedSemi, tonalityLimit);
            stretch.setFormantSemitones(0.0f, formants);
        }
    }

    void appendInterleaved(const float* src, int frames) {
        if (frames <= 0 || src == nullptr) return;
        ensureStagingCapacity(stagingFrames + frames + 64);
        int baseOut = stagingFrames;
        if (channels == 2) {
            float* lPtr = inPtrs[0] + baseOut;
            float* rPtr = inPtrs[1] + baseOut;
            for (int i = 0; i < frames; ++i) {
                lPtr[i] = src[i * 2];
                rPtr[i] = src[i * 2 + 1];
            }
        } else if (channels == 1) {
            std::memcpy(inPtrs[0] + baseOut, src, static_cast<size_t>(frames) * sizeof(float));
        } else {
            for (int i = 0; i < frames; ++i) {
                int sBase = i * channels;
                for (int c = 0; c < channels; ++c) {
                    inPtrs[c][baseOut + i] = src[sBase + c];
                }
            }
        }
        stagingFrames += frames;
    }

    void writeInterleaved(float* dst, int dstOffsetFrames, int frameCount) const {
        if (frameCount <= 0) return;
        float* out = dst + static_cast<size_t>(dstOffsetFrames) * channels;
        if (channels == 2) {
            const float* lPtr = outPtrs[0];
            const float* rPtr = outPtrs[1];
            for (int i = 0; i < frameCount; ++i) {
                out[i * 2] = lPtr[i];
                out[i * 2 + 1] = rPtr[i];
            }
        } else if (channels == 1) {
            std::memcpy(out, outPtrs[0], static_cast<size_t>(frameCount) * sizeof(float));
        } else {
            for (int i = 0; i < frameCount; ++i) {
                int dBase = i * channels;
                for (int c = 0; c < channels; ++c) {
                    out[dBase + c] = outPtrs[c][i];
                }
            }
        }
    }

    int processAvailable(float tempo, float* dst, int maxOutFrames) {
        if (dst == nullptr || maxOutFrames <= 0) return 0;
        float safeTempo = std::clamp(tempo, 0.25f, 2.0f);

        if (!primed) {
            int seekLen = stretch.outputSeekLength(safeTempo);
            if (stagingFrames < seekLen) {
                return 0;
            }
            stretch.outputSeek(inPtrs.data(), seekLen);
            consumeStagingPrefix(seekLen);
            inputFracAccum = 0.0;
            primed = true;
        }

        int stepOut = std::max(64, stretch.intervalSamples());
        ensureChunkOutCapacity(stepOut);
        int emitted = 0;

        while (emitted + stepOut <= maxOutFrames) {
            double exactIn = static_cast<double>(stepOut) * static_cast<double>(safeTempo) + inputFracAccum;
            int stepIn = static_cast<int>(std::floor(exactIn));
            if (stepIn < 1) stepIn = 1;
            if (stagingFrames < stepIn) {
                break;
            }
            inputFracAccum = exactIn - static_cast<double>(stepIn);

            stretch.process(inPtrs.data(), stepIn, outPtrs.data(), stepOut);
            writeInterleaved(dst, emitted, stepOut);
            consumeStagingPrefix(stepIn);
            emitted += stepOut;
        }

        return emitted;
    }

    int flushEndOfStream(float tempo, float* dst, int maxOutFrames) {
        if (dst == nullptr || maxOutFrames <= 0) return 0;
        float safeTempo = std::clamp(tempo, 0.25f, 2.0f);
        int emitted = 0;

        if (!primed) {
            if (stagingFrames <= 0) return 0;
            int realFrames = stagingFrames;
            int seekLen = stretch.outputSeekLength(safeTempo);
            if (stagingFrames < seekLen) {
                ensureStagingCapacity(seekLen + 64);
                int pad = seekLen - stagingFrames;
                for (int c = 0; c < channels; ++c) {
                    std::memset(inPtrs[c] + stagingFrames, 0, static_cast<size_t>(pad) * sizeof(float));
                }
                stagingFrames = seekLen;
            }
            stretch.outputSeek(inPtrs.data(), seekLen);
            consumeStagingPrefix(seekLen);
            inputFracAccum = 0.0;
            primed = true;

            int shortOut = std::clamp(
                static_cast<int>(std::llround(static_cast<double>(realFrames) / static_cast<double>(safeTempo))),
                1,
                maxOutFrames
            );
            ensureChunkOutCapacity(shortOut);
            stretch.flush(outPtrs.data(), shortOut, safeTempo);
            writeInterleaved(dst, 0, shortOut);
            reset();
            return shortOut;
        }

        // First drain any full intervals
        emitted += processAvailable(safeTempo, dst, maxOutFrames);

        // Drain any remaining sub-interval staged frames cleanly
        if (stagingFrames > 0 && emitted < maxOutFrames) {
            int remIn = stagingFrames;
            int targetOut = static_cast<int>(std::llround(static_cast<double>(remIn) / static_cast<double>(safeTempo)));
            targetOut = std::clamp(targetOut, 1, maxOutFrames - emitted);
            ensureChunkOutCapacity(targetOut);
            stretch.process(inPtrs.data(), remIn, outPtrs.data(), targetOut);
            writeInterleaved(dst, emitted, targetOut);
            stagingFrames = 0;
            emitted += targetOut;
        }

        // Flush synthesis tail buffered inside SignalsmithStretch using exact active latencies
        int exactTail = static_cast<int>(std::llround(
            static_cast<double>(stretch.inputLatency()) / static_cast<double>(safeTempo) +
            static_cast<double>(stretch.outputLatency())
        ));
        int tailOut = std::clamp(exactTail, 0, maxOutFrames - emitted);
        if (tailOut > 0) {
            ensureChunkOutCapacity(tailOut);
            stretch.flush(outPtrs.data(), tailOut, safeTempo);
            writeInterleaved(dst, emitted, tailOut);
            emitted += tailOut;
        }

        reset();
        return emitted;
    }
};

SignalsmithEngine* fromHandle(jlong handle) {
    return reinterpret_cast<SignalsmithEngine*>(static_cast<uintptr_t>(handle));
}

} // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_example_audio_SignalsmithNativeEngine_nativeCreate(JNIEnv*, jclass) {
    auto* engine = new SignalsmithEngine();
    return static_cast<jlong>(reinterpret_cast<uintptr_t>(engine));
}

JNIEXPORT void JNICALL
Java_com_example_audio_SignalsmithNativeEngine_nativeDestroy(JNIEnv*, jclass, jlong handle) {
    delete fromHandle(handle);
}

JNIEXPORT void JNICALL
Java_com_example_audio_SignalsmithNativeEngine_nativeConfigure(
    JNIEnv*, jclass, jlong handle, jint sampleRate, jint channels, jint qualityMode
) {
    auto* engine = fromHandle(handle);
    if (!engine) return;
    engine->configure(sampleRate, channels, qualityMode);
}

JNIEXPORT void JNICALL
Java_com_example_audio_SignalsmithNativeEngine_nativeReset(JNIEnv*, jclass, jlong handle) {
    auto* engine = fromHandle(handle);
    if (!engine) return;
    engine->reset();
}

JNIEXPORT void JNICALL
Java_com_example_audio_SignalsmithNativeEngine_nativeSetParameters(
    JNIEnv*, jclass, jlong handle, jfloat semitones, jboolean preserveFormants
) {
    auto* engine = fromHandle(handle);
    if (!engine) return;
    engine->setParameters(semitones, preserveFormants == JNI_TRUE);
}

JNIEXPORT jint JNICALL
Java_com_example_audio_SignalsmithNativeEngine_nativeGetIntervalSamples(JNIEnv*, jclass, jlong handle) {
    auto* engine = fromHandle(handle);
    return engine ? static_cast<jint>(engine->stretch.intervalSamples()) : 1024;
}

JNIEXPORT jint JNICALL
Java_com_example_audio_SignalsmithNativeEngine_nativeGetSeekLength(
    JNIEnv*, jclass, jlong handle, jfloat tempo
) {
    auto* engine = fromHandle(handle);
    if (!engine) return 4096;
    return static_cast<jint>(engine->stretch.outputSeekLength(std::clamp(tempo, 0.25f, 2.0f)));
}

JNIEXPORT jint JNICALL
Java_com_example_audio_SignalsmithNativeEngine_nativeGetLatencySamples(JNIEnv*, jclass, jlong handle) {
    auto* engine = fromHandle(handle);
    if (!engine) return 4096;
    return static_cast<jint>(engine->stretch.inputLatency() + engine->stretch.outputLatency());
}

JNIEXPORT jint JNICALL
Java_com_example_audio_SignalsmithNativeEngine_nativeGetStagedFrames(JNIEnv*, jclass, jlong handle) {
    auto* engine = fromHandle(handle);
    return engine ? static_cast<jint>(engine->stagingFrames) : 0;
}

JNIEXPORT jboolean JNICALL
Java_com_example_audio_SignalsmithNativeEngine_nativeIsPrimed(JNIEnv*, jclass, jlong handle) {
    auto* engine = fromHandle(handle);
    return (engine && engine->primed) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_example_audio_SignalsmithNativeEngine_nativePushInterleavedDirect(
    JNIEnv* env, jclass, jlong handle, jobject directInBuf, jint frames
) {
    auto* engine = fromHandle(handle);
    if (!engine || !directInBuf || frames <= 0) return;
    auto* ptr = static_cast<const float*>(env->GetDirectBufferAddress(directInBuf));
    if (!ptr) return;
    engine->appendInterleaved(ptr, frames);
}

JNIEXPORT jint JNICALL
Java_com_example_audio_SignalsmithNativeEngine_nativeProcessDirect(
    JNIEnv* env, jclass, jlong handle, jfloat tempo, jobject directOutBuf, jint maxOutFrames
) {
    auto* engine = fromHandle(handle);
    if (!engine || !directOutBuf || maxOutFrames <= 0) return 0;
    auto* ptr = static_cast<float*>(env->GetDirectBufferAddress(directOutBuf));
    if (!ptr) return 0;
    return static_cast<jint>(engine->processAvailable(tempo, ptr, maxOutFrames));
}

JNIEXPORT jint JNICALL
Java_com_example_audio_SignalsmithNativeEngine_nativeFlushEosDirect(
    JNIEnv* env, jclass, jlong handle, jfloat tempo, jobject directOutBuf, jint maxOutFrames
) {
    auto* engine = fromHandle(handle);
    if (!engine || !directOutBuf || maxOutFrames <= 0) return 0;
    auto* ptr = static_cast<float*>(env->GetDirectBufferAddress(directOutBuf));
    if (!ptr) return 0;
    return static_cast<jint>(engine->flushEndOfStream(tempo, ptr, maxOutFrames));
}

} // extern "C"
