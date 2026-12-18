#include <jni.h>
#include <algorithm>
#include <array>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <vector>

namespace {

constexpr double kPi = 3.14159265358979323846;
constexpr double kTwoPi = 2.0 * kPi;
constexpr float kHadamardNorm = 0.35355338f;
constexpr float kDenormalGuard = 1e-18f;
constexpr float kWetScale = 0.92f;

inline float sanitizeFinite(float x) {
    return std::isfinite(x) ? x : 0.0f;
}

inline float estimateTruePeak4x(float s0, float s1, float s2, float s3) {
    float peak = std::max(std::fabs(s1), std::fabs(s2));
    const float p1 = std::fabs(-0.0722f * s0 + 0.8752f * s1 + 0.2449f * s2 - 0.0479f * s3);
    if (p1 > peak) peak = p1;
    const float p2 = std::fabs(-0.1042f * s0 + 0.6042f * s1 + 0.6042f * s2 - 0.1042f * s3);
    if (p2 > peak) peak = p2;
    const float p3 = std::fabs(-0.0479f * s0 + 0.2449f * s1 + 0.8752f * s2 - 0.0722f * s3);
    if (p3 > peak) peak = p3;
    return peak;
}

// ============================================================================
// 1. Native 2x Oversampled De-Cramped 5-Band EQ + Bass Boost + Preamp
// ============================================================================
struct BiquadCoeffs {
    float b0 = 1.0f, b1 = 0.0f, b2 = 0.0f, a1 = 0.0f, a2 = 0.0f;
};

struct NativeEqEngine {
    int sampleRate = 44100;
    int channels = 2;
    float targetGain = 1.0f;
    float activeGain = 1.0f;
    std::array<BiquadCoeffs, 6> stages;
    // 6 stages * channels
    std::vector<float> x1, x2, y1, y2;

    // 2x oversampling linear-phase half-band FIR (47 taps, symmetric Blackman window)
    // Ruler-flat to 18 kHz (-0.002 dB round-trip), -0.25 dB at 20 kHz, -77 dB stopband.
    // Stored as exact polyphase branches: 12 symmetric nonzero even taps + center tap 0.5.
    static constexpr int kHbTaps = 47;
    static constexpr int kHbHalf = 23;
    static constexpr int kHbPolyLen = 24;
    static constexpr int kHbPairs = 12;
    std::array<float, kHbPairs> hbEven{};
    float hbCenter = 0.5f;
    std::vector<float> upInHist;    // kHbPolyLen * channels (1x input history)
    std::vector<float> downEvenHist; // kHbPolyLen * channels (y1 history)
    std::vector<float> downOddHist;  // kHbPolyLen * channels (y0 history)
    int polyPos = 0;

    NativeEqEngine(int sr, int ch) : sampleRate(sr), channels(ch) {
        x1.assign(6 * ch, 0.0f);
        x2.assign(6 * ch, 0.0f);
        y1.assign(6 * ch, 0.0f);
        y2.assign(6 * ch, 0.0f);
        upInHist.assign(kHbPolyLen * ch, 0.0f);
        downEvenHist.assign(kHbPolyLen * ch, 0.0f);
        downOddHist.assign(kHbPolyLen * ch, 0.0f);
        buildHalfBandKernel();
    }

    void buildHalfBandKernel() {
        std::array<double, kHbTaps> raw{};
        double sum = 0.0;
        for (int i = 0; i < kHbTaps; ++i) {
            const double x = static_cast<double>(i - kHbHalf);
            const double sinc = (std::fabs(x) < 1e-9) ? 0.5 : (std::sin(kPi * 0.5 * x) / (kPi * x));
            const double norm = static_cast<double>(i) / static_cast<double>(kHbTaps - 1);
            // Blackman window
            const double win = 0.42 - 0.5 * std::cos(kTwoPi * norm) + 0.08 * std::cos(2.0 * kTwoPi * norm);
            raw[i] = sinc * win;
            sum += raw[i];
        }
        const double inv = (sum > 1e-9) ? (1.0 / sum) : 1.0;
        for (int m = 0; m < kHbPairs; ++m) {
            hbEven[m] = static_cast<float>(raw[2 * m] * inv);
        }
        hbCenter = static_cast<float>(raw[kHbHalf] * inv);
    }

    void reset() {
        std::fill(x1.begin(), x1.end(), 0.0f);
        std::fill(x2.begin(), x2.end(), 0.0f);
        std::fill(y1.begin(), y1.end(), 0.0f);
        std::fill(y2.begin(), y2.end(), 0.0f);
        std::fill(upInHist.begin(), upInHist.end(), 0.0f);
        std::fill(downEvenHist.begin(), downEvenHist.end(), 0.0f);
        std::fill(downOddHist.begin(), downOddHist.end(), 0.0f);
        polyPos = 0;
        activeGain = targetGain;
    }

    static BiquadCoeffs makeUnity() { return {}; }

    static BiquadCoeffs makePeaking(double freqHz, double q, double gainDb, double fs) {
        if (std::fabs(gainDb) < 0.05) return makeUnity();
        const double a = std::pow(10.0, gainDb / 40.0);
        const double w0 = kTwoPi * std::clamp(freqHz, 20.0, fs * 0.45) / fs;
        const double cosW0 = std::cos(w0);
        const double alpha = std::sin(w0) / (2.0 * q);
        const double rawA0 = 1.0 + alpha / a;
        return {
            static_cast<float>((1.0 + alpha * a) / rawA0),
            static_cast<float>((-2.0 * cosW0) / rawA0),
            static_cast<float>((1.0 - alpha * a) / rawA0),
            static_cast<float>((-2.0 * cosW0) / rawA0),
            static_cast<float>((1.0 - alpha / a) / rawA0)
        };
    }

    static BiquadCoeffs makeLowShelf(double freqHz, double gainDb, double fs) {
        if (std::fabs(gainDb) < 0.05) return makeUnity();
        const double a = std::pow(10.0, gainDb / 40.0);
        const double w0 = kTwoPi * std::clamp(freqHz, 20.0, fs * 0.45) / fs;
        const double cosW0 = std::cos(w0);
        const double alpha = std::sin(w0) / 2.0 * std::sqrt((a + 1.0 / a) * (1.0 / 0.9 - 1.0) + 2.0);
        const double twoSqrtAAlpha = 2.0 * std::sqrt(a) * alpha;
        const double rawA0 = (a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha;
        return {
            static_cast<float>((a * ((a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha)) / rawA0),
            static_cast<float>((2.0 * a * ((a - 1.0) - (a + 1.0) * cosW0)) / rawA0),
            static_cast<float>((a * ((a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha)) / rawA0),
            static_cast<float>((-2.0 * ((a - 1.0) + (a + 1.0) * cosW0)) / rawA0),
            static_cast<float>(((a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha) / rawA0)
        };
    }

    static BiquadCoeffs makeHighShelf(double freqHz, double gainDb, double fs) {
        if (std::fabs(gainDb) < 0.05) return makeUnity();
        const double a = std::pow(10.0, gainDb / 40.0);
        const double w0 = kTwoPi * std::clamp(freqHz, 20.0, fs * 0.45) / fs;
        const double cosW0 = std::cos(w0);
        const double alpha = std::sin(w0) / 2.0 * std::sqrt((a + 1.0 / a) * (1.0 / 0.9 - 1.0) + 2.0);
        const double twoSqrtAAlpha = 2.0 * std::sqrt(a) * alpha;
        const double rawA0 = (a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha;
        return {
            static_cast<float>((a * ((a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha)) / rawA0),
            static_cast<float>((-2.0 * a * ((a - 1.0) + (a + 1.0) * cosW0)) / rawA0),
            static_cast<float>((a * ((a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha)) / rawA0),
            static_cast<float>((2.0 * ((a - 1.0) - (a + 1.0) * cosW0)) / rawA0),
            static_cast<float>(((a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha) / rawA0)
        };
    }

    void updateCoeffs(const float* bands5, float bassBoostDb, float preampDb, bool enabled) {
        if (!enabled) {
            targetGain = 1.0f;
            for (auto& st : stages) st = makeUnity();
            return;
        }
        // Design biquads at 2x oversampled rate for de-cramped analog-like HF curves
        const double fs2 = std::max(8000.0, static_cast<double>(sampleRate)) * 2.0;
        targetGain = static_cast<float>(std::pow(10.0, static_cast<double>(preampDb) / 20.0));
        stages[0] = makeLowShelf(60.0, bands5[0], fs2);
        stages[1] = makePeaking(230.0, 1.1, bands5[1], fs2);
        stages[2] = makePeaking(910.0, 1.1, bands5[2], fs2);
        stages[3] = makePeaking(3600.0, 1.1, bands5[3], fs2);
        stages[4] = makeHighShelf(std::min(14000.0, sampleRate * 0.44), bands5[4], fs2);
        stages[5] = makeLowShelf(95.0, bassBoostDb, fs2);
    }

    void snapTargets() { activeGain = targetGain; }

    inline float runCascade(float v, int ch) {
        for (int st = 0; st < 6; ++st) {
            const int idx = st * channels + ch;
            const auto& c = stages[st];
            const float out = c.b0 * v + c.b1 * x1[idx] + c.b2 * x2[idx]
                            - c.a1 * y1[idx] - c.a2 * y2[idx];
            x2[idx] = x1[idx];
            x1[idx] = v;
            y2[idx] = y1[idx];
            y1[idx] = out;
            v = out;
        }
        return sanitizeFinite(v);
    }

    void processInterleaved(float* data, int frames) {
        const int chCount = channels;
        const float tgt = targetGain;
        float gain = activeGain;

        for (int f = 0; f < frames; ++f) {
            gain += (tgt - gain) * 0.008f;
            const int base = f * chCount;
            const int pos = polyPos;
            int idxMid = pos - 11;
            if (idxMid < 0) idxMid += kHbPolyLen;
            for (int ch = 0; ch < chCount; ++ch) {
                const float inSample = data[base + ch] * gain;
                const int hBase = ch * kHbPolyLen;

                // Polyphase 2x upsample: s0 uses 12 symmetric even tap pairs; s1 is center tap * 2
                upInHist[hBase + pos] = inSample;
                float s0 = 0.0f;
                int a = pos;
                int b = pos + 1;
                if (b >= kHbPolyLen) b -= kHbPolyLen;
                for (int m = 0; m < kHbPairs; ++m) {
                    s0 += (upInHist[hBase + a] + upInHist[hBase + b]) * hbEven[m];
                    if (--a < 0) a += kHbPolyLen;
                    if (++b >= kHbPolyLen) b -= kHbPolyLen;
                }
                s0 *= 2.0f;
                const float s1 = upInHist[hBase + idxMid] * (2.0f * hbCenter);

                // Filter both oversampled points through de-cramped 2x biquad cascade
                const float y0 = runCascade(s0, ch);
                const float y1v = runCascade(s1, ch);

                // Polyphase anti-alias decimate: y0 hits center tap, y1 hits 12 symmetric pairs
                downOddHist[hBase + pos] = y0;
                downEvenHist[hBase + pos] = y1v;
                float dec = downOddHist[hBase + idxMid] * hbCenter;
                int da = pos;
                int db = pos + 1;
                if (db >= kHbPolyLen) db -= kHbPolyLen;
                for (int m = 0; m < kHbPairs; ++m) {
                    dec += (downEvenHist[hBase + da] + downEvenHist[hBase + db]) * hbEven[m];
                    if (--da < 0) da += kHbPolyLen;
                    if (++db >= kHbPolyLen) db -= kHbPolyLen;
                }
                data[base + ch] = sanitizeFinite(dec);
            }
            if (++polyPos >= kHbPolyLen) polyPos = 0;
        }
        activeGain = gain;
    }
};

// ============================================================================
// 2. Native 8x8 Fast Walsh-Hadamard FDN Reverb
// ============================================================================
struct NativeReverbEngine {
    static constexpr std::array<int, 8> kPrimes{613, 739, 887, 1061, 1277, 1493, 1741, 2017};
    int sampleRate = 44100;
    int channels = 2;

    bool enabled = false;
    int presetId = 0; // 0=ROOM, 1=PLATE, 2=HALL, 3=CATHEDRAL
    float wetMix = 0.2f;
    float dryMix = 0.9f;
    float roomSize = 0.5f;
    float damping = 0.45f;
    float width = 0.85f;

    float currentWet = 0.0f;
    float currentDry = 1.0f;
    float currentFeedback = 0.74f;
    float currentDamp1 = 0.25f;
    float currentDamp2 = 0.75f;
    float currentWidth = 0.85f;

    std::vector<float> preDelayL, preDelayR;
    int preDelayLen = 1;
    int preDelayWrite = 0;
    int activePreDelay = 308;
    int crossfadeFrom = 308;
    int crossfadeRem = 0;

    double lfoPhaseA = 0.0;
    double lfoPhaseB = 1.7;
    double lfoIncA = 0.00006;
    double lfoIncB = 0.00010;

    float hpCoeff = 0.978f;
    float hpInL = 0.0f, hpOutL = 0.0f, hpInR = 0.0f, hpOutR = 0.0f;
    float warmCoeff = 0.6f;
    float warmL = 0.0f, warmR = 0.0f;

    std::array<std::vector<float>, 8> lines;
    std::array<int, 8> idx{};
    std::array<float, 8> dampStore{};

    NativeReverbEngine(int sr, int ch) : sampleRate(sr), channels(ch) {
        const double scale = static_cast<double>(sr) / 44100.0;
        preDelayLen = std::max(112, static_cast<int>(std::lround(sr * 0.050)));
        preDelayL.assign(preDelayLen, 0.0f);
        preDelayR.assign(preDelayLen, 0.0f);
        hpCoeff = std::clamp(static_cast<float>(std::exp(-kTwoPi * 155.0 / sr)), 0.80f, 0.995f);
        warmCoeff = std::clamp(static_cast<float>(std::exp(-kTwoPi * 7800.0 / sr)), 0.05f, 0.92f);
        lfoIncA = (kTwoPi * 0.43) / static_cast<double>(sr);
        lfoIncB = (kTwoPi * 0.71) / static_cast<double>(sr);
        for (int i = 0; i < 8; ++i) {
            const int len = std::max(32, static_cast<int>(std::lround(kPrimes[i] * scale)));
            lines[i].assign(len, 0.0f);
        }
        reset();
    }

    int preDelayForPreset(int p) const {
        float ms = 0.007f;
        if (p == 1) ms = 0.012f;
        else if (p == 2) ms = 0.017f;
        else if (p == 3) ms = 0.023f;
        return std::clamp(static_cast<int>(std::lround(sampleRate * ms)), 1, (preDelayLen * 3) / 5);
    }

    void reset() {
        std::fill(preDelayL.begin(), preDelayL.end(), 0.0f);
        std::fill(preDelayR.begin(), preDelayR.end(), 0.0f);
        preDelayWrite = 0;
        crossfadeRem = 0;
        hpInL = hpOutL = hpInR = hpOutR = 0.0f;
        warmL = warmR = 0.0f;
        for (int i = 0; i < 8; ++i) {
            std::fill(lines[i].begin(), lines[i].end(), 0.0f);
            idx[i] = 0;
            dampStore[i] = 0.0f;
        }
    }

    void setParams(bool en, int pId, float wet, float dry, float room, float damp, float w) {
        enabled = en;
        presetId = pId;
        wetMix = std::clamp(wet, 0.0f, 1.0f);
        dryMix = std::clamp(dry, 0.0f, 1.0f);
        roomSize = std::clamp(room, 0.05f, 0.98f);
        damping = std::clamp(damp, 0.0f, 1.0f);
        width = std::clamp(w, 0.0f, 1.0f);
    }

    void snapTargets() {
        currentWet = enabled ? wetMix * kWetScale : 0.0f;
        currentDry = enabled ? dryMix : 1.0f;
        currentFeedback = 0.56f + roomSize * 0.37f;
        currentDamp1 = damping * 0.52f;
        currentDamp2 = 1.0f - currentDamp1;
        currentWidth = width;
        activePreDelay = preDelayForPreset(presetId);
        crossfadeFrom = activePreDelay;
        crossfadeRem = 0;
    }

    void processInterleaved(float* data, int frames, bool isTailDrain) {
        const float targetWet = (enabled && !isTailDrain) ? wetMix * kWetScale : 0.0f;
        const float targetDry = (enabled && !isTailDrain) ? dryMix : (isTailDrain ? 0.0f : 1.0f);
        const float targetFb = 0.56f + roomSize * 0.37f;
        const float targetDamp1 = damping * 0.52f;
        const float targetWidth = width;
        const int targetPd = preDelayForPreset(presetId);
        if (targetPd != activePreDelay) {
            crossfadeFrom = activePreDelay;
            activePreDelay = targetPd;
            crossfadeRem = 512;
        }

        const int earlySamples = std::clamp((activePreDelay * 13) / 8, activePreDelay + 1, preDelayLen - 1);
        const int oldPd = std::clamp(crossfadeFrom, 1, preDelayLen - 1);
        const int oldEarly = std::clamp((oldPd * 13) / 8, oldPd + 1, preDelayLen - 1);
        const int fadeStart = static_cast<int>(frames * 0.65f);
        const int fadeSpan = std::max(1, frames - fadeStart);
        const float warmB = 1.0f - warmCoeff;
        const int chCount = channels;

        for (int f = 0; f < frames; ++f) {
            if (!isTailDrain) {
                currentWet += (targetWet - currentWet) * 0.004f;
                currentDry += (targetDry - currentDry) * 0.004f;
            }
            currentFeedback += (targetFb - currentFeedback) * 0.005f;
            currentDamp1 += (targetDamp1 - currentDamp1) * 0.005f;
            currentDamp2 = 1.0f - currentDamp1;
            currentWidth += (targetWidth - currentWidth) * 0.005f;
            const float wet1 = (1.0f + currentWidth) * 0.5f;
            const float wet2 = (1.0f - currentWidth) * 0.5f;

            const int base = f * chCount;
            float dryL = 0.0f, dryR = 0.0f;
            if (!isTailDrain) {
                if (chCount == 1) {
                    dryL = dryR = data[f];
                } else {
                    dryL = data[base];
                    dryR = data[base + 1];
                }
            }

            int r1 = preDelayWrite - activePreDelay; if (r1 < 0) r1 += preDelayLen;
            int r2 = preDelayWrite - earlySamples; if (r2 < 0) r2 += preDelayLen;
            float erL = preDelayL[r1] * 0.76f + preDelayR[r2] * 0.24f;
            float erR = preDelayR[r1] * 0.76f + preDelayL[r2] * 0.24f;
            if (crossfadeRem > 0) {
                int o1 = preDelayWrite - oldPd; if (o1 < 0) o1 += preDelayLen;
                int o2 = preDelayWrite - oldEarly; if (o2 < 0) o2 += preDelayLen;
                const float oldErL = preDelayL[o1] * 0.76f + preDelayR[o2] * 0.24f;
                const float oldErR = preDelayR[o1] * 0.76f + preDelayL[o2] * 0.24f;
                const float mix = static_cast<float>(crossfadeRem) / 512.0f;
                erL = erL * (1.0f - mix) + oldErL * mix;
                erR = erR * (1.0f - mix) + oldErR * mix;
                --crossfadeRem;
            }
            preDelayL[preDelayWrite] = dryL;
            preDelayR[preDelayWrite] = dryR;
            if (++preDelayWrite >= preDelayLen) preDelayWrite = 0;

            const float hpL = erL - hpInL + hpCoeff * hpOutL; hpInL = erL; hpOutL = hpL;
            const float hpR = erR - hpInR + hpCoeff * hpOutR; hpInR = erR; hpOutR = hpR;

            lfoPhaseA += lfoIncA; if (lfoPhaseA > kTwoPi) lfoPhaseA -= kTwoPi;
            lfoPhaseB += lfoIncB; if (lfoPhaseB > kTwoPi) lfoPhaseB -= kTwoPi;
            const float modA = static_cast<float>((std::sin(lfoPhaseA) + 1.0) * 1.15);
            const float modB = static_cast<float>((std::sin(lfoPhaseB) + 1.0) * 1.15);
            const int modIntA = static_cast<int>(modA); const float fracA = modA - modIntA;
            const int modIntB = static_cast<int>(modB); const float fracB = modB - modIntB;

            std::array<float, 8> taps{};
            {
                const int len0 = static_cast<int>(lines[0].size());
                int mA = idx[0] - modIntA; if (mA < 0) mA += len0;
                int mB = mA - 1; if (mB < 0) mB += len0;
                taps[0] = lines[0][mA] + fracA * (lines[0][mB] - lines[0][mA]);
            }
            {
                const int len1 = static_cast<int>(lines[1].size());
                int mA = idx[1] - modIntB; if (mA < 0) mA += len1;
                int mB = mA - 1; if (mB < 0) mB += len1;
                taps[1] = lines[1][mA] + fracB * (lines[1][mB] - lines[1][mA]);
            }
            for (int i = 2; i < 8; ++i) taps[i] = lines[i][idx[i]];
            for (int i = 0; i < 8; ++i) dampStore[i] = taps[i] * currentDamp2 + dampStore[i] * currentDamp1;

            // Fast Walsh-Hadamard 8x8 butterfly
            const float a0 = dampStore[0] + dampStore[1], a1 = dampStore[0] - dampStore[1];
            const float a2 = dampStore[2] + dampStore[3], a3 = dampStore[2] - dampStore[3];
            const float a4 = dampStore[4] + dampStore[5], a5 = dampStore[4] - dampStore[5];
            const float a6 = dampStore[6] + dampStore[7], a7 = dampStore[6] - dampStore[7];

            const float b0 = a0 + a2, b1 = a1 + a3, b2 = a0 - a2, b3 = a1 - a3;
            const float b4 = a4 + a6, b5 = a5 + a7, b6 = a4 - a6, b7 = a5 - a7;

            const float h0 = b0 + b4, h1 = b1 + b5, h2 = b2 + b6, h3 = b3 + b7;
            const float h4 = b0 - b4, h5 = b1 - b5, h6 = b2 - b6, h7 = b3 - b7;

            const float fbGain = currentFeedback * kHadamardNorm;
            const float mid = (hpL + hpR) * 0.5f;
            const float side = (hpL - hpR) * 0.5f;

            lines[0][idx[0]] = h0 * fbGain + hpL * 0.36f + kDenormalGuard;
            lines[1][idx[1]] = h1 * fbGain + hpR * 0.36f + kDenormalGuard;
            lines[2][idx[2]] = h2 * fbGain + mid * 0.36f + kDenormalGuard;
            lines[3][idx[3]] = h3 * fbGain + side * 0.36f + kDenormalGuard;
            lines[4][idx[4]] = h4 * fbGain - hpL * 0.32f + kDenormalGuard;
            lines[5][idx[5]] = h5 * fbGain - hpR * 0.32f + kDenormalGuard;
            lines[6][idx[6]] = h6 * fbGain + (hpL * 0.7f + hpR * 0.3f) * 0.32f + kDenormalGuard;
            lines[7][idx[7]] = h7 * fbGain + (hpR * 0.7f - hpL * 0.3f) * 0.32f + kDenormalGuard;

            for (int i = 0; i < 8; ++i) {
                if (++idx[i] >= static_cast<int>(lines[i].size())) idx[i] = 0;
            }

            const float outL = (dampStore[0] - dampStore[1] + dampStore[2] - dampStore[3] + dampStore[4] - dampStore[5] + dampStore[6] - dampStore[7]) * 0.35f;
            const float outR = (dampStore[0] + dampStore[1] - dampStore[2] - dampStore[3] + dampStore[4] + dampStore[5] - dampStore[6] - dampStore[7]) * 0.35f;
            warmL = warmL * warmCoeff + (outL + hpL * 0.08f) * warmB;
            warmR = warmR * warmCoeff + (outR + hpR * 0.08f) * warmB;

            const float tailGain = (isTailDrain && f >= fadeStart)
                ? (1.0f - static_cast<float>(f - fadeStart) / static_cast<float>(fadeSpan))
                : 1.0f;

            if (chCount == 1) {
                const float monoWet = (warmL + warmR) * 0.5f;
                data[f] = sanitizeFinite((dryL * currentDry + monoWet * currentWet) * tailGain);
            } else {
                const float finalL = sanitizeFinite((dryL * currentDry + (warmL * wet1 + warmR * wet2) * currentWet) * tailGain);
                const float finalR = sanitizeFinite((dryR * currentDry + (warmR * wet1 + warmL * wet2) * currentWet) * tailGain);
                data[base] = finalL;
                data[base + 1] = finalR;
                if (chCount > 2) {
                    const float center = (finalL + finalR) * 0.5f;
                    for (int extra = 2; extra < chCount; ++extra) data[base + extra] = center;
                }
            }
        }
    }
};

// ============================================================================
// 3. Native 4 ms Lookahead True-Peak Mastering Limiter
// ============================================================================
struct NativeLimiterEngine {
    int sampleRate = 44100;
    int channels = 2;
    int lookahead = 176;
    float ceiling = 0.96605086f;
    float attackCoeff = 0.9f;
    float releaseCoeff = 0.9998f;
    float currentGain = 1.0f;

    std::vector<float> ring;
    std::vector<float> peakRing;
    std::vector<float> h0, h1, h2;
    int writeIdx = 0;
    int filled = 0;
    int overCount = 0;

    NativeLimiterEngine(int sr, int ch) : sampleRate(sr), channels(ch) {
        lookahead = std::clamp(static_cast<int>(std::lround(sr * 0.004)), 32, 1024);
        attackCoeff = std::clamp(static_cast<float>(std::exp(-1.0 / std::max(4.0, lookahead * 0.30))), 0.0f, 0.999f);
        releaseCoeff = std::clamp(static_cast<float>(std::exp(-1.0 / std::max(16.0, sr * 0.120))), 0.90f, 0.99999f);
        ring.assign(lookahead * ch, 0.0f);
        peakRing.assign(lookahead, 0.0f);
        h0.assign(ch, 0.0f);
        h1.assign(ch, 0.0f);
        h2.assign(ch, 0.0f);
    }

    void reset() {
        std::fill(ring.begin(), ring.end(), 0.0f);
        std::fill(peakRing.begin(), peakRing.end(), 0.0f);
        std::fill(h0.begin(), h0.end(), 0.0f);
        std::fill(h1.begin(), h1.end(), 0.0f);
        std::fill(h2.begin(), h2.end(), 0.0f);
        writeIdx = 0;
        filled = 0;
        overCount = 0;
        currentGain = 1.0f;
    }

    int processInterleaved(const float* in, int frames, float* out, float ceilLinear) {
        ceiling = std::clamp(ceilLinear, 0.1f, 0.999f);
        const int chCount = channels;
        int emitted = 0;
        for (int f = 0; f < frames; ++f) {
            const int inBase = f * chCount;
            float framePeak = 0.0f;
            for (int ch = 0; ch < chCount; ++ch) {
                const float clean = sanitizeFinite(in[inBase + ch]);
                const float tp = estimateTruePeak4x(h0[ch], h1[ch], h2[ch], clean);
                h0[ch] = h1[ch]; h1[ch] = h2[ch]; h2[ch] = clean;
                if (tp > framePeak) framePeak = tp;
            }
            const float oldPk = peakRing[writeIdx];
            if (oldPk > ceiling && overCount > 0) --overCount;
            peakRing[writeIdx] = framePeak;
            if (framePeak > ceiling) ++overCount;

            if (filled >= lookahead) {
                float targetGain = 1.0f;
                if (overCount > 0) {
                    float windowMax = ceiling;
                    for (int k = 0; k < lookahead; ++k) {
                        if (peakRing[k] > windowMax) windowMax = peakRing[k];
                    }
                    targetGain = std::clamp(ceiling / windowMax, 0.01f, 1.0f);
                }
                currentGain = (targetGain < currentGain)
                    ? (targetGain + attackCoeff * (currentGain - targetGain))
                    : (targetGain + releaseCoeff * (currentGain - targetGain));
                const int outBase = emitted * chCount;
                const int rBase = writeIdx * chCount;
                for (int ch = 0; ch < chCount; ++ch) {
                    out[outBase + ch] = std::clamp(ring[rBase + ch] * currentGain, -ceiling, ceiling);
                }
                ++emitted;
            } else {
                ++filled;
            }

            const int wBase = writeIdx * chCount;
            for (int ch = 0; ch < chCount; ++ch) {
                ring[wBase + ch] = sanitizeFinite(in[inBase + ch]);
            }
            if (++writeIdx >= lookahead) writeIdx = 0;
        }
        return emitted;
    }

    int flushInterleaved(float* out, int maxFrames, float ceilLinear) {
        ceiling = std::clamp(ceilLinear, 0.1f, 0.999f);
        const int pending = std::min(filled, maxFrames);
        if (pending <= 0) return 0;
        const int chCount = channels;
        int readIdx = writeIdx - filled;
        while (readIdx < 0) readIdx += lookahead;
        for (int f = 0; f < pending; ++f) {
            currentGain = 1.0f + releaseCoeff * (currentGain - 1.0f);
            const int rBase = readIdx * chCount;
            const int oBase = f * chCount;
            for (int ch = 0; ch < chCount; ++ch) {
                out[oBase + ch] = std::clamp(ring[rBase + ch] * currentGain, -ceiling, ceiling);
            }
            if (++readIdx >= lookahead) readIdx = 0;
        }
        filled -= pending;
        if (filled <= 0) {
            reset();
        }
        return pending;
    }
};

} // namespace

extern "C" {

// EQ JNI
JNIEXPORT jlong JNICALL
Java_com_example_audio_NativeDspEffects_nativeEqCreate(JNIEnv*, jclass, jint sr, jint ch) {
    if (sr < 8000 || sr > 192000 || ch <= 0 || ch > 8) return 0L;
    return reinterpret_cast<jlong>(new NativeEqEngine(sr, ch));
}
JNIEXPORT void JNICALL
Java_com_example_audio_NativeDspEffects_nativeEqDestroy(JNIEnv*, jclass, jlong h) {
    delete reinterpret_cast<NativeEqEngine*>(h);
}
JNIEXPORT void JNICALL
Java_com_example_audio_NativeDspEffects_nativeEqReset(JNIEnv*, jclass, jlong h) {
    if (auto* e = reinterpret_cast<NativeEqEngine*>(h)) e->reset();
}
JNIEXPORT void JNICALL
Java_com_example_audio_NativeDspEffects_nativeEqUpdateCoeffs(
    JNIEnv* env, jclass, jlong h, jfloatArray bandsArr, jfloat bassDb, jfloat preampDb, jboolean enabled
) {
    auto* e = reinterpret_cast<NativeEqEngine*>(h);
    if (!e || !bandsArr || env->GetArrayLength(bandsArr) < 5) return;
    jfloat bands[5];
    env->GetFloatArrayRegion(bandsArr, 0, 5, bands);
    e->updateCoeffs(bands, bassDb, preampDb, enabled == JNI_TRUE);
}
JNIEXPORT void JNICALL
Java_com_example_audio_NativeDspEffects_nativeEqSnap(JNIEnv*, jclass, jlong h) {
    if (auto* e = reinterpret_cast<NativeEqEngine*>(h)) e->snapTargets();
}
JNIEXPORT void JNICALL
Java_com_example_audio_NativeDspEffects_nativeEqProcess(
    JNIEnv* env, jclass, jlong h, jfloatArray buf, jint frames
) {
    auto* e = reinterpret_cast<NativeEqEngine*>(h);
    if (!e || !buf || frames <= 0) return;
    if (static_cast<jlong>(frames) * e->channels > env->GetArrayLength(buf)) return;
    jfloat* ptr = env->GetFloatArrayElements(buf, nullptr);
    if (!ptr) return;
    e->processInterleaved(ptr, frames);
    env->ReleaseFloatArrayElements(buf, ptr, 0);
}

// Reverb JNI
JNIEXPORT jlong JNICALL
Java_com_example_audio_NativeDspEffects_nativeReverbCreate(JNIEnv*, jclass, jint sr, jint ch) {
    if (sr < 8000 || sr > 192000 || ch <= 0 || ch > 8) return 0L;
    return reinterpret_cast<jlong>(new NativeReverbEngine(sr, ch));
}
JNIEXPORT void JNICALL
Java_com_example_audio_NativeDspEffects_nativeReverbDestroy(JNIEnv*, jclass, jlong h) {
    delete reinterpret_cast<NativeReverbEngine*>(h);
}
JNIEXPORT void JNICALL
Java_com_example_audio_NativeDspEffects_nativeReverbReset(JNIEnv*, jclass, jlong h) {
    if (auto* r = reinterpret_cast<NativeReverbEngine*>(h)) r->reset();
}
JNIEXPORT void JNICALL
Java_com_example_audio_NativeDspEffects_nativeReverbSetParams(
    JNIEnv*, jclass, jlong h, jboolean enabled, jint presetId, jfloat wet, jfloat dry, jfloat room, jfloat damp, jfloat width
) {
    if (auto* r = reinterpret_cast<NativeReverbEngine*>(h)) {
        r->setParams(enabled == JNI_TRUE, presetId, wet, dry, room, damp, width);
    }
}
JNIEXPORT void JNICALL
Java_com_example_audio_NativeDspEffects_nativeReverbSnap(JNIEnv*, jclass, jlong h) {
    if (auto* r = reinterpret_cast<NativeReverbEngine*>(h)) r->snapTargets();
}
JNIEXPORT void JNICALL
Java_com_example_audio_NativeDspEffects_nativeReverbProcess(
    JNIEnv* env, jclass, jlong h, jfloatArray buf, jint frames, jboolean isTailDrain
) {
    auto* r = reinterpret_cast<NativeReverbEngine*>(h);
    if (!r || !buf || frames <= 0) return;
    if (static_cast<jlong>(frames) * r->channels > env->GetArrayLength(buf)) return;
    jfloat* ptr = env->GetFloatArrayElements(buf, nullptr);
    if (!ptr) return;
    r->processInterleaved(ptr, frames, isTailDrain == JNI_TRUE);
    env->ReleaseFloatArrayElements(buf, ptr, 0);
}

// Limiter JNI
JNIEXPORT jlong JNICALL
Java_com_example_audio_NativeDspEffects_nativeLimiterCreate(JNIEnv*, jclass, jint sr, jint ch) {
    if (sr < 8000 || sr > 192000 || ch <= 0 || ch > 8) return 0L;
    return reinterpret_cast<jlong>(new NativeLimiterEngine(sr, ch));
}
JNIEXPORT void JNICALL
Java_com_example_audio_NativeDspEffects_nativeLimiterDestroy(JNIEnv*, jclass, jlong h) {
    delete reinterpret_cast<NativeLimiterEngine*>(h);
}
JNIEXPORT void JNICALL
Java_com_example_audio_NativeDspEffects_nativeLimiterReset(JNIEnv*, jclass, jlong h) {
    if (auto* l = reinterpret_cast<NativeLimiterEngine*>(h)) l->reset();
}
JNIEXPORT jint JNICALL
Java_com_example_audio_NativeDspEffects_nativeLimiterProcess(
    JNIEnv* env, jclass, jlong h, jfloatArray inArr, jint frames, jfloatArray outArr, jfloat ceiling
) {
    auto* l = reinterpret_cast<NativeLimiterEngine*>(h);
    if (!l || !inArr || !outArr || frames <= 0) return 0;
    const jlong needed = static_cast<jlong>(frames) * l->channels;
    if (needed > env->GetArrayLength(inArr) || needed > env->GetArrayLength(outArr)) return 0;
    jfloat* inPtr = env->GetFloatArrayElements(inArr, nullptr);
    jfloat* outPtr = env->GetFloatArrayElements(outArr, nullptr);
    if (!inPtr || !outPtr) {
        if (inPtr) env->ReleaseFloatArrayElements(inArr, inPtr, JNI_ABORT);
        if (outPtr) env->ReleaseFloatArrayElements(outArr, outPtr, JNI_ABORT);
        return 0;
    }
    const int emitted = l->processInterleaved(inPtr, frames, outPtr, ceiling);
    env->ReleaseFloatArrayElements(inArr, inPtr, JNI_ABORT);
    env->ReleaseFloatArrayElements(outArr, outPtr, 0);
    return emitted;
}
JNIEXPORT jint JNICALL
Java_com_example_audio_NativeDspEffects_nativeLimiterFlush(
    JNIEnv* env, jclass, jlong h, jfloatArray outArr, jint maxFrames, jfloat ceiling
) {
    auto* l = reinterpret_cast<NativeLimiterEngine*>(h);
    if (!l || !outArr || maxFrames <= 0) return 0;
    if (static_cast<jlong>(maxFrames) * l->channels > env->GetArrayLength(outArr)) return 0;
    jfloat* outPtr = env->GetFloatArrayElements(outArr, nullptr);
    if (!outPtr) return 0;
    const int flushed = l->flushInterleaved(outPtr, maxFrames, ceiling);
    env->ReleaseFloatArrayElements(outArr, outPtr, 0);
    return flushed;
}
JNIEXPORT jfloat JNICALL
Java_com_example_audio_NativeDspEffects_nativeLimiterGain(JNIEnv*, jclass, jlong h) {
    auto* l = reinterpret_cast<NativeLimiterEngine*>(h);
    return l ? l->currentGain : 1.0f;
}

} // extern "C"
