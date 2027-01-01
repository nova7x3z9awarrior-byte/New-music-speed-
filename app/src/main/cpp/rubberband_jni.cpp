// Real-time JNI bridge for official Rubber Band Library 4.0.0
// Configured with the exact engine options from nivaca/slowdown-android/app/src/main/cpp/engine.cpp
#include <jni.h>
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <memory>
#include <mutex>
#include <vector>

#include "rubberband/RubberBandStretcher.h"

namespace {

using RubberBand::RubberBandStretcher;

constexpr int QUALITY_HIGH = 0;   // R3 Studio (OptionEngineFiner | OptionWindowStandard)
constexpr int QUALITY_LIGHT = 1;  // R3 Light  (OptionEngineFiner | OptionWindowShort)
constexpr int QUALITY_R2 = 2;     // R2 Crisp  (OptionEngineFaster | OptionTransientsCrisp)

constexpr RubberBandStretcher::Options COMMON_OPTIONS =
    RubberBandStretcher::OptionProcessRealTime |
    RubberBandStretcher::OptionChannelsTogether |
    RubberBandStretcher::OptionPitchHighConsistency;

RubberBandStretcher::Options optionsForQuality(int quality, bool preserveFormants) {
    RubberBandStretcher::Options opts = COMMON_OPTIONS;
    switch (quality) {
        case QUALITY_LIGHT:
            opts |= RubberBandStretcher::OptionEngineFiner | RubberBandStretcher::OptionWindowShort;
            break;
        case QUALITY_R2:
            opts |= RubberBandStretcher::OptionEngineFaster | RubberBandStretcher::OptionTransientsCrisp;
            break;
        case QUALITY_HIGH:
        default:
            opts |= RubberBandStretcher::OptionEngineFiner | RubberBandStretcher::OptionWindowStandard;
            break;
    }
    opts |= preserveFormants
        ? RubberBandStretcher::OptionFormantPreserved
        : RubberBandStretcher::OptionFormantShifted;
    return opts;
}

struct RubberBandSession {
    std::mutex mutex;
    int sampleRate = 44100;
    int channels = 2;
    int quality = QUALITY_HIGH;
    bool preserveFormants = true;
    double timeRatio = 1.0;
    double pitchScale = 1.0;
    std::unique_ptr<RubberBandStretcher> stretcher;

    // Pre-allocated planar buffers to avoid real-time heap churn
    std::vector<std::vector<float>> inPlanar;
    std::vector<const float*> inPtrs;
    std::vector<std::vector<float>> outPlanar;
    std::vector<float*> outPtrs;

    RubberBandSession(int sr, int ch, int q, bool formants)
        : sampleRate(sr),
          channels(ch),
          quality(q),
          preserveFormants(formants),
          inPlanar(static_cast<size_t>(ch)),
          inPtrs(static_cast<size_t>(ch), nullptr),
          outPlanar(static_cast<size_t>(ch)),
          outPtrs(static_cast<size_t>(ch), nullptr) {
        RubberBandStretcher::setDefaultDebugLevel(0);
        stretcher = std::make_unique<RubberBandStretcher>(
            static_cast<size_t>(sampleRate),
            static_cast<size_t>(channels),
            optionsForQuality(quality, preserveFormants),
            timeRatio,
            pitchScale
        );
        stretcher->setMaxProcessSize(4096);
    }

    void ensureInCapacity(size_t frames) {
        for (int c = 0; c < channels; ++c) {
            if (inPlanar[c].size() < frames) {
                inPlanar[c].resize(frames);
            }
            inPtrs[c] = inPlanar[c].data();
        }
    }

    void ensureOutCapacity(size_t frames) {
        for (int c = 0; c < channels; ++c) {
            if (outPlanar[c].size() < frames) {
                outPlanar[c].resize(frames);
            }
            outPtrs[c] = outPlanar[c].data();
        }
    }
};

RubberBandSession* asSession(jlong handle) {
    return reinterpret_cast<RubberBandSession*>(static_cast<intptr_t>(handle));
}

}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_example_music_audio_RubberBandNative_nativeCreate(
    JNIEnv*, jobject, jint sampleRate, jint channels, jint quality, jboolean preserveFormants
) {
    if (sampleRate <= 0 || channels <= 0 || channels > 8) return 0L;
    auto* session = new (std::nothrow) RubberBandSession(
        sampleRate,
        channels,
        quality,
        preserveFormants == JNI_TRUE
    );
    return static_cast<jlong>(reinterpret_cast<intptr_t>(session));
}

JNIEXPORT void JNICALL
Java_com_example_music_audio_RubberBandNative_nativeDestroy(
    JNIEnv*, jobject, jlong handle
) {
    auto* session = asSession(handle);
    if (!session) return;
    delete session;
}

JNIEXPORT void JNICALL
Java_com_example_music_audio_RubberBandNative_nativeReset(
    JNIEnv*, jobject, jlong handle
) {
    auto* session = asSession(handle);
    if (!session) return;
    std::lock_guard<std::mutex> lock(session->mutex);
    if (session->stretcher) {
        session->stretcher->reset();
    }
}

JNIEXPORT void JNICALL
Java_com_example_music_audio_RubberBandNative_nativeSetTimeRatio(
    JNIEnv*, jobject, jlong handle, jdouble timeRatio
) {
    auto* session = asSession(handle);
    if (!session) return;
    std::lock_guard<std::mutex> lock(session->mutex);
    const double clamped = std::clamp(static_cast<double>(timeRatio), 1.0 / 3.0, 4.0);
    session->timeRatio = clamped;
    if (session->stretcher) {
        session->stretcher->setTimeRatio(clamped);
    }
}

JNIEXPORT void JNICALL
Java_com_example_music_audio_RubberBandNative_nativeSetPitchScale(
    JNIEnv*, jobject, jlong handle, jdouble pitchScale
) {
    auto* session = asSession(handle);
    if (!session) return;
    std::lock_guard<std::mutex> lock(session->mutex);
    const double clamped = std::clamp(static_cast<double>(pitchScale), 0.25, 4.0);
    session->pitchScale = clamped;
    if (session->stretcher) {
        session->stretcher->setPitchScale(clamped);
    }
}

JNIEXPORT void JNICALL
Java_com_example_music_audio_RubberBandNative_nativeSetFormantsPreserved(
    JNIEnv*, jobject, jlong handle, jboolean preserved
) {
    auto* session = asSession(handle);
    if (!session) return;
    std::lock_guard<std::mutex> lock(session->mutex);
    const bool p = (preserved == JNI_TRUE);
    session->preserveFormants = p;
    if (session->stretcher) {
        session->stretcher->setFormantOption(
            p ? RubberBandStretcher::OptionFormantPreserved
              : RubberBandStretcher::OptionFormantShifted
        );
    }
}

JNIEXPORT jint JNICALL
Java_com_example_music_audio_RubberBandNative_nativeGetStartDelay(
    JNIEnv*, jobject, jlong handle
) {
    auto* session = asSession(handle);
    if (!session) return 0;
    std::lock_guard<std::mutex> lock(session->mutex);
    return session->stretcher ? static_cast<jint>(session->stretcher->getStartDelay()) : 0;
}

JNIEXPORT jint JNICALL
Java_com_example_music_audio_RubberBandNative_nativeProcessInterleaved(
    JNIEnv* env,
    jobject,
    jlong handle,
    jfloatArray inInterleaved,
    jint inFrames,
    jboolean isFinal,
    jfloatArray outInterleaved,
    jint maxOutFrames
) {
    auto* session = asSession(handle);
    if (!session || !session->stretcher || !outInterleaved || maxOutFrames <= 0) return 0;

    std::lock_guard<std::mutex> lock(session->mutex);
    const int ch = session->channels;
    const int frames = std::max(0, static_cast<int>(inFrames));

    if (frames > 0 && inInterleaved != nullptr) {
        jfloat* src = env->GetFloatArrayElements(inInterleaved, nullptr);
        if (!src) return 0;
        const size_t chunkMax = 4096;
        session->ensureInCapacity(std::min(static_cast<size_t>(frames), chunkMax));
        int offset = 0;
        while (offset < frames) {
            const int take = std::min(frames - offset, static_cast<int>(chunkMax));
            for (int i = 0; i < take; ++i) {
                const int base = (offset + i) * ch;
                for (int c = 0; c < ch; ++c) {
                    session->inPlanar[c][i] = src[base + c];
                }
            }
            const bool finalChunk = (isFinal == JNI_TRUE) && (offset + take >= frames);
            session->stretcher->process(
                session->inPtrs.data(),
                static_cast<size_t>(take),
                finalChunk
            );
            offset += take;
        }
        env->ReleaseFloatArrayElements(inInterleaved, src, JNI_ABORT);
    } else if (isFinal == JNI_TRUE) {
        session->ensureInCapacity(1);
        for (int c = 0; c < ch; ++c) {
            session->inPlanar[c][0] = 0.0f;
        }
        session->stretcher->process(session->inPtrs.data(), 0, true);
    }

    const int avail = session->stretcher->available();
    if (avail <= 0) return 0;

    const int toRead = std::min(avail, static_cast<int>(maxOutFrames));
    session->ensureOutCapacity(static_cast<size_t>(toRead));
    const size_t retrieved = session->stretcher->retrieve(
        session->outPtrs.data(),
        static_cast<size_t>(toRead)
    );
    if (retrieved == 0) return 0;

    jfloat* dst = env->GetFloatArrayElements(outInterleaved, nullptr);
    if (!dst) return 0;
    for (size_t i = 0; i < retrieved; ++i) {
        const size_t base = i * static_cast<size_t>(ch);
        for (int c = 0; c < ch; ++c) {
            dst[base + static_cast<size_t>(c)] = session->outPlanar[c][i];
        }
    }
    env->ReleaseFloatArrayElements(outInterleaved, dst, 0);
    return static_cast<jint>(retrieved);
}

JNIEXPORT jint JNICALL
Java_com_example_music_audio_RubberBandNative_nativeAvailable(
    JNIEnv*, jobject, jlong handle
) {
    auto* session = asSession(handle);
    if (!session || !session->stretcher) return 0;
    std::lock_guard<std::mutex> lock(session->mutex);
    const int avail = session->stretcher->available();
    return avail > 0 ? static_cast<jint>(avail) : 0;
}

}  // extern "C"
