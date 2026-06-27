#pragma once

#include <oboe/Oboe.h>
#include <atomic>
#include <array>
#include <memory>
#include <cstdint>

class AudioEngine : public oboe::AudioStreamDataCallback,
                    public oboe::AudioStreamErrorCallback {
public:
    // Exposed so the free popBytes() helper in AudioEngine.cpp can use them.
    static constexpr size_t QUEUE_SIZE = 1u << 21;   // 2 MB, must be power of 2
    static constexpr size_t QUEUE_MASK = QUEUE_SIZE - 1;

    AudioEngine();
    ~AudioEngine() override;

    bool start();
    void stop();

    // Called from Kotlin pump thread to feed PCM bytes (mono, 16-bit, 48kHz)
    size_t pushAudio(const uint8_t* data, size_t len);

    // Master-clock trigger time (ns). 0 = no trigger yet.
    void setStartTime(int64_t masterNs) { mStartTimeMasterNs.store(masterNs); }

    // master = local + offset
    void setMasterOffset(int64_t offsetNs) { mMasterOffsetNs.store(offsetNs); }

    double  getLatencyMs()    const { return mLatencyMs.load(); }
    bool    isTriggered()     const { return mTriggered.load(); }
    int32_t getBufferFrames() const { return mBufferFrames.load(); }

    // ---- Oboe callbacks ----
    oboe::DataCallbackResult onAudioReady(oboe::AudioStream* stream,
                                          void* audioData,
                                          int32_t numFrames) override;
    void onErrorAfterClose(oboe::AudioStream* stream, oboe::Result error) override;

private:
    std::shared_ptr<oboe::AudioStream> mStream;

    // Lock-free SPSC byte ring buffer
    std::array<uint8_t, QUEUE_SIZE> mQueue;
    std::atomic<size_t> mWriteIdx{0};   // Kotlin pump writes
    std::atomic<size_t> mReadIdx{0};    // audio callback reads

    // Sync state
    std::atomic<int64_t> mStartTimeMasterNs{0};
    std::atomic<int64_t> mMasterOffsetNs{0};
    std::atomic<bool>    mTriggered{false};

    // Diagnostics
    std::atomic<double>  mLatencyMs{0.0};
    std::atomic<int32_t> mBufferFrames{0};

    int32_t mSampleRate = 48000;
    int32_t mChannelCount = 1;
    static constexpr int32_t kBytesPerFrame = 2;       // mono 16-bit
};