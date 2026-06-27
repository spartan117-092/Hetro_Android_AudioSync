#include "AudioEngine.h"
#include <android/log.h>
#include <cstring>
#include <algorithm>
#include <ctime>

#define LOGD(...) __android_log_print(ANDROID_LOG_DEBUG, "OboeEngine", __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "OboeEngine", __VA_ARGS__)

static inline int64_t nowMonotonicNs() {
    struct timespec ts{};
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (int64_t)ts.tv_sec * 1'000'000'000LL + ts.tv_nsec;
}

AudioEngine::AudioEngine() = default;
AudioEngine::~AudioEngine() { stop(); }

bool AudioEngine::start() {
    oboe::AudioStreamBuilder b;
    b.setDirection(oboe::Direction::Output)
     ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
     ->setSharingMode(oboe::SharingMode::Exclusive)
     ->setFormat(oboe::AudioFormat::I16)
     ->setSampleRate(mSampleRate)
     ->setChannelCount(mChannelCount)
     ->setDataCallback(this)
     ->setErrorCallback(this)
     ->setUsage(oboe::Usage::Media)
     ->setContentType(oboe::ContentType::Music);

    auto result = b.openStream(mStream);
    if (result != oboe::Result::OK) {
        LOGE("openStream failed: %s", oboe::convertToText(result));
        return false;
    }

    // Adopt actual sample rate (device may pick different)
    mSampleRate = mStream->getSampleRate();
    mChannelCount = mStream->getChannelCount();

    // Set buffer size to 2 bursts for stability + low latency
    int32_t burst = mStream->getFramesPerBurst();
    mStream->setBufferSizeInFrames(burst * 2);
    mBufferFrames.store(mStream->getBufferSizeInFrames());

    LOGD("Stream opened: %d Hz, %d ch, burst=%d, buf=%d, perf=%d, share=%d",
         mSampleRate, mChannelCount, burst, mBufferFrames.load(),
         (int)mStream->getPerformanceMode(),
         (int)mStream->getSharingMode());

    result = mStream->requestStart();
    if (result != oboe::Result::OK) {
        LOGE("requestStart failed: %s", oboe::convertToText(result));
        return false;
    }
    return true;
}

void AudioEngine::stop() {
    if (mStream) {
        mStream->stop();
        mStream->close();
        mStream.reset();
    }
}

size_t AudioEngine::pushAudio(const uint8_t* data, size_t len) {
    size_t w = mWriteIdx.load(std::memory_order_relaxed);
    size_t r = mReadIdx.load(std::memory_order_acquire);
    size_t free = QUEUE_SIZE - (w - r);
    size_t toWrite = std::min(len, free);

    size_t pos = w & QUEUE_MASK;
    size_t first = std::min(toWrite, QUEUE_SIZE - pos);
    std::memcpy(&mQueue[pos], data, first);
    if (toWrite > first)
        std::memcpy(&mQueue[0], data + first, toWrite - first);

    mWriteIdx.store(w + toWrite, std::memory_order_release);
    return toWrite;
}

static size_t popBytes(std::array<uint8_t, AudioEngine::QUEUE_SIZE>& q,
                      std::atomic<size_t>& readIdx,
                      std::atomic<size_t>& writeIdx,
                      uint8_t* dst, size_t want) {
    size_t r = readIdx.load(std::memory_order_relaxed);
    size_t w = writeIdx.load(std::memory_order_acquire);
    size_t avail = w - r;
    size_t toRead = std::min(want, avail);

    size_t pos = r & AudioEngine::QUEUE_MASK;
    size_t first = std::min(toRead, AudioEngine::QUEUE_SIZE - pos);
    std::memcpy(dst, &q[pos], first);
    if (toRead > first)
        std::memcpy(dst + first, &q[0], toRead - first);

    readIdx.store(r + toRead, std::memory_order_release);
    return toRead;
}

oboe::DataCallbackResult
AudioEngine::onAudioReady(oboe::AudioStream* stream,
                          void* audioData, int32_t numFrames) {
    auto* out = static_cast<int16_t*>(audioData);
    const size_t bytesWanted = (size_t)numFrames * kBytesPerFrame;

    // ── 1. Compute presentation time of the FIRST frame of this batch (master clock) ──
    int64_t nowLocal = nowMonotonicNs();
    int64_t framesWritten = stream->getFramesWritten();   // before this batch is added

    int64_t firstFrameLocalNs = nowLocal;                 // fallback if no timestamp
    auto tsResult = stream->getTimestamp(CLOCK_MONOTONIC);
    if (tsResult) {
        auto ts = tsResult.value();
        firstFrameLocalNs = ts.timestamp +
            ((framesWritten - ts.position) * 1'000'000'000LL) / mSampleRate;
    }

    int64_t offset = mMasterOffsetNs.load();
    int64_t firstFrameMasterNs = firstFrameLocalNs + offset;
    // int64_t nowMaster           = nowLocal + offset;

    // Live latency: time from "now" until this batch's first frame reaches speaker
    double latencyMs = (firstFrameLocalNs - nowLocal) / 1'000'000.0;
    mLatencyMs.store(latencyMs);

    // ── 2. Trigger logic ──
    int64_t startTime = mStartTimeMasterNs.load();
    bool triggered = mTriggered.load();
    int32_t silenceFrames = 0;

    if (!triggered) {
        if (startTime == 0 || firstFrameMasterNs < startTime) {
            // Whole batch is before trigger → all silence
            std::memset(out, 0, bytesWanted);
            return oboe::DataCallbackResult::Continue;
        }
        // Trigger lands inside (or before) this batch
        int64_t diffNs = startTime - firstFrameMasterNs;
        if (diffNs > 0) {
            silenceFrames = (int32_t)((diffNs * mSampleRate) / 1'000'000'000LL);
            silenceFrames = std::min(silenceFrames, numFrames);
        }
        mTriggered.store(true);
        LOGD("TRIGGER fired: silenceFrames=%d, totalFrames=%d, latency=%.2f ms",
             silenceFrames, numFrames, latencyMs);
    }

    // ── 3. Fill silence portion (if any) ──
    if (silenceFrames > 0) {
        std::memset(out, 0, (size_t)silenceFrames * kBytesPerFrame);
    }

    // ── 4. Fill real audio portion from ring buffer ──
    int32_t realFrames = numFrames - silenceFrames;
    if (realFrames > 0) {
        size_t want = (size_t)realFrames * kBytesPerFrame;
        size_t got  = popBytes(mQueue, mReadIdx, mWriteIdx,
                               reinterpret_cast<uint8_t*>(out + silenceFrames),
                               want);
        if (got < want) {
            // Underrun → zero-fill remainder (avoid clicks)
            std::memset(reinterpret_cast<uint8_t*>(out + silenceFrames) + got,
                        0, want - got);
        }
    }

    return oboe::DataCallbackResult::Continue;
}

void AudioEngine::onErrorAfterClose(oboe::AudioStream*, oboe::Result error) {
    LOGE("Stream error: %s", oboe::convertToText(error));
}