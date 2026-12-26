#include "transcriber.h"

#include <algorithm>
#include <cctype>
#include <cmath>

#include "whisper.h"

namespace speech {
namespace {

constexpr int kSamplesPerMs = WHISPER_SAMPLE_RATE / 1000;
// Whisper rejects anything shorter than a second.
constexpr int kMinSamples = WHISPER_SAMPLE_RATE;
constexpr int64_t kLongestWordMs = 2000;

// The alignment puts a token's time at the end of its sound, about this much late. Measured on speech
// with known word times. scripts/sync_error.py scores it against words timed by hand.
constexpr int64_t kAlignmentLagMs = 100;

constexpr int kFrameMs = 10;

// Loudness of each 10 ms of audio.
std::vector<float> frame_levels(const float* samples, int count) {
    const int size = kFrameMs * kSamplesPerMs;
    std::vector<float> levels(static_cast<size_t>(count / size));
    for (size_t f = 0; f < levels.size(); ++f) {
        float sum = 0;
        for (int i = 0; i < size; ++i) {
            const float v = samples[f * static_cast<size_t>(size) + static_cast<size_t>(i)];
            sum += v * v;
        }
        levels[f] = std::sqrt(sum / static_cast<float>(size));
    }
    return levels;
}

// Only word ends are known. In running speech a word starts where the last one ended; after a pause,
// it starts where the sound does. So skip the quiet frames at the front of [from, to).
int64_t skip_silence(const std::vector<float>& levels, int64_t from, int64_t to) {
    const size_t first = static_cast<size_t>(from / kFrameMs);
    const size_t last = std::min(static_cast<size_t>(to / kFrameMs), levels.size());
    if (first >= last) return from;
    const float loudest = *std::max_element(levels.begin() + static_cast<long>(first), levels.begin() + static_cast<long>(last));
    size_t f = first;
    while (f < last && levels[f] < loudest * 0.1f) ++f;
    return f == first ? from : static_cast<int64_t>(f) * kFrameMs;
}

bool has_letter(const std::string& text) {
    return std::any_of(text.begin(), text.end(), [](char c) {
        const auto u = static_cast<unsigned char>(c);
        return u >= 0x80 || std::isalnum(u) != 0;
    });
}

// Non-speech such as "[BLANK_AUDIO]" or "(applause)" arrives as bracketed words.
void drop_bracketed(std::vector<TimedWord>& words) {
    std::vector<TimedWord> kept;
    char closing = 0;
    for (auto& w : words) {
        if (closing == 0 && (w.text.front() == '[' || w.text.front() == '(')) closing = w.text.front() == '[' ? ']' : ')';
        if (closing == 0) {
            kept.push_back(std::move(w));
        } else if (w.text.find(closing) != std::string::npos) {
            closing = 0;
        }
    }
    words = std::move(kept);
}

whisper_context_params context_params() {
    whisper_context_params params = whisper_context_default_params();
    params.use_gpu = false;
    params.flash_attn = false;  // word alignment needs the attention weights flash attention skips
    params.dtw_token_timestamps = true;
    params.dtw_aheads_preset = WHISPER_AHEADS_TINY_EN;
    return params;
}

}  // namespace

std::unique_ptr<Transcriber> Transcriber::load(const std::string& model_path, int threads) {
    whisper_context* context = whisper_init_from_file_with_params(model_path.c_str(), context_params());
    return context == nullptr ? nullptr : std::unique_ptr<Transcriber>(new Transcriber(context, threads));
}

std::unique_ptr<Transcriber> Transcriber::load(whisper_model_loader& loader, int threads) {
    whisper_context* context = whisper_init_with_params(&loader, context_params());
    return context == nullptr ? nullptr : std::unique_ptr<Transcriber>(new Transcriber(context, threads));
}

Transcriber::~Transcriber() { whisper_free(context_); }

bool Transcriber::transcribe(const float* samples, int count, std::vector<TimedWord>& out) {
    out.clear();
    cancelled_ = false;
    std::vector<float> padded;
    const int real_count = count;
    if (count < kMinSamples) {
        padded.assign(samples, samples + count);
        padded.resize(kMinSamples, 0.0f);
        samples = padded.data();
        count = kMinSamples;
    }

    whisper_full_params params = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    params.n_threads = threads_;
    params.language = "en";
    params.no_context = true;  // stretches may be done in any order, so none depends on another
    params.token_timestamps = true;
    params.suppress_nst = true;
    params.print_progress = false;
    params.print_realtime = false;
    params.print_timestamps = false;
    params.abort_callback = [](void* self) { return static_cast<Transcriber*>(self)->cancelled_.load(); };
    params.abort_callback_user_data = this;
    if (whisper_full(context_, params, samples, count) != 0 || cancelled_) return false;

    const whisper_token first_special = whisper_token_eot(context_);
    const int64_t length_ms = real_count / kSamplesPerMs;
    for (int s = 0; s < whisper_full_n_segments(context_); ++s) {
        const size_t segment_first = out.size();
        for (int t = 0; t < whisper_full_n_tokens(context_, s); ++t) {
            const whisper_token_data data = whisper_full_get_token_data(context_, s, t);
            if (data.id >= first_special) continue;
            const std::string text = whisper_full_get_token_text(context_, s, t);
            if (text.empty()) continue;
            const int64_t end = data.t_dtw < 0 ? data.t1 * 10 : data.t_dtw * 10 - kAlignmentLagMs;
            // A leading space starts a word; other tokens (endings, punctuation) continue it.
            const bool starts = text[0] == ' ' || out.size() == segment_first;
            if (starts) {
                const size_t from = text.find_first_not_of(' ');
                if (from == std::string::npos) continue;
                out.push_back({text.substr(from), 0, end});
            } else {
                out.back().text += text;
                // Punctuation is silent, and can be aligned to the pause after the word.
                if (has_letter(text)) out.back().end_ms = end;
            }
        }
    }

    out.erase(std::remove_if(out.begin(), out.end(), [](const TimedWord& w) { return w.text.empty(); }), out.end());
    // Starts come from the word before, so they must be found before any word is dropped.
    const std::vector<float> levels = frame_levels(samples, count);
    int64_t previous_end = 0;
    for (TimedWord& w : out) {
        w.end_ms = std::clamp(w.end_ms, previous_end, std::max(previous_end, length_ms));
        w.start_ms = skip_silence(levels, std::max(previous_end, w.end_ms - kLongestWordMs), w.end_ms);
        previous_end = w.end_ms;
    }
    drop_bracketed(out);
    return true;
}

}  // namespace speech
