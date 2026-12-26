#pragma once

#include <atomic>
#include <cstdint>
#include <memory>
#include <string>
#include <vector>

struct whisper_context;
struct whisper_model_loader;

namespace speech {

struct TimedWord {
    std::string text;
    int64_t start_ms;
    int64_t end_ms;
};

// Turns up to 30 s of 16 kHz mono audio into words with times. Not thread-safe, except cancel().
class Transcriber {
public:
    // Loads Whisper tiny.en, from a file or from a loader (for a model inside the APK). Null on failure.
    static std::unique_ptr<Transcriber> load(const std::string& model_path, int threads);
    static std::unique_ptr<Transcriber> load(whisper_model_loader& loader, int threads);
    ~Transcriber();
    Transcriber(const Transcriber&) = delete;
    Transcriber& operator=(const Transcriber&) = delete;

    // Word times are relative to the first sample. Returns false on failure or when cancelled.
    bool transcribe(const float* samples, int count, std::vector<TimedWord>& out);

    // Makes a transcribe() running on another thread stop early.
    void cancel() { cancelled_ = true; }

private:
    Transcriber(whisper_context* context, int threads) : context_(context), threads_(threads) {}

    whisper_context* context_;
    int threads_;
    std::atomic<bool> cancelled_{false};
};

}  // namespace speech
