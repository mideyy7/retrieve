// Desktop tool: transcribes a 16 kHz mono 16-bit WAV with the code the app uses, one 30 s stretch at
// a time. Prints "stretch_start_ms  stretch_end_ms  start_ms  end_ms  word" per line, tab separated.
#include <chrono>
#include <cstdio>
#include <cstring>
#include <fstream>
#include <iterator>
#include <vector>

#include "transcriber.h"

int main(int argc, char** argv) {
    if (argc < 3) {
        std::fprintf(stderr, "usage: %s model.bin audio.wav [threads]\n", argv[0]);
        return 2;
    }
    std::ifstream file(argv[2], std::ios::binary);
    std::vector<char> bytes((std::istreambuf_iterator<char>(file)), {});
    size_t data = 0;
    for (size_t i = 12; i + 8 <= bytes.size();) {
        uint32_t size;
        std::memcpy(&size, &bytes[i + 4], 4);
        if (std::memcmp(&bytes[i], "data", 4) == 0) {
            data = i + 8;
            break;
        }
        i += 8 + size + (size & 1);
    }
    if (data == 0) return 1;
    std::vector<float> samples((bytes.size() - data) / 2);
    for (size_t i = 0; i < samples.size(); ++i) {
        int16_t v;
        std::memcpy(&v, &bytes[data + 2 * i], 2);
        samples[i] = static_cast<float>(v) / 32768.0f;
    }

    auto model = speech::Transcriber::load(argv[1], argc > 3 ? std::atoi(argv[3]) : 4);
    if (!model) return 1;
    const size_t step = 28 * 16000, length = 30 * 16000;
    const auto begin = std::chrono::steady_clock::now();
    for (size_t at = 0; at < samples.size(); at += step) {
        const size_t count = std::min(length, samples.size() - at);
        std::vector<speech::TimedWord> words;
        if (!model->transcribe(&samples[at], static_cast<int>(count), words)) return 1;
        const long long offset = static_cast<long long>(at / 16);
        for (const auto& w : words) {
            std::printf("%lld\t%lld\t%lld\t%lld\t%s\n", offset, offset + static_cast<long long>(count / 16),
                        offset + w.start_ms, offset + w.end_ms, w.text.c_str());
        }
    }
    const double seconds = std::chrono::duration<double>(std::chrono::steady_clock::now() - begin).count();
    std::fprintf(stderr, "%.1f s of audio in %.1f s\n", static_cast<double>(samples.size()) / 16000.0, seconds);
    return 0;
}
