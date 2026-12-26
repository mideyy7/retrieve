#include <android/asset_manager_jni.h>
#include <jni.h>

#include <string>
#include <vector>

#include "transcriber.h"
#include "whisper.h"

using speech::Transcriber;

extern "C" JNIEXPORT jlong JNICALL
Java_com_mideyy7_retrieve_speech_SpeechModel_nativeLoad(JNIEnv* env, jobject, jobject assets, jstring name, jint threads) {
    const char* path = env->GetStringUTFChars(name, nullptr);
    AAsset* asset = AAssetManager_open(AAssetManager_fromJava(env, assets), path, AASSET_MODE_STREAMING);
    env->ReleaseStringUTFChars(name, path);
    if (asset == nullptr) return 0;
    whisper_model_loader loader{};
    loader.context = asset;
    loader.read = [](void* a, void* out, size_t size) -> size_t {
        const int n = AAsset_read(static_cast<AAsset*>(a), out, size);
        return n > 0 ? static_cast<size_t>(n) : 0;
    };
    loader.eof = [](void* a) { return AAsset_getRemainingLength64(static_cast<AAsset*>(a)) <= 0; };
    loader.close = [](void*) {};
    auto model = Transcriber::load(loader, threads);
    AAsset_close(asset);
    return reinterpret_cast<jlong>(model.release());
}

// One "start_ms \t end_ms \t word \n" per word, as UTF-8 bytes; null on failure or when cancelled.
extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_mideyy7_retrieve_speech_SpeechModel_nativeTranscribe(JNIEnv* env, jobject, jlong handle, jfloatArray samples) {
    std::vector<float> pcm(static_cast<size_t>(env->GetArrayLength(samples)));
    env->GetFloatArrayRegion(samples, 0, static_cast<jsize>(pcm.size()), pcm.data());
    std::vector<speech::TimedWord> words;
    if (!reinterpret_cast<Transcriber*>(handle)->transcribe(pcm.data(), static_cast<int>(pcm.size()), words)) return nullptr;
    std::string out;
    for (const auto& w : words) {
        out += std::to_string(w.start_ms) + '\t' + std::to_string(w.end_ms) + '\t' + w.text + '\n';
    }
    jbyteArray bytes = env->NewByteArray(static_cast<jsize>(out.size()));
    if (bytes != nullptr) {
        env->SetByteArrayRegion(bytes, 0, static_cast<jsize>(out.size()), reinterpret_cast<const jbyte*>(out.data()));
    }
    return bytes;
}

extern "C" JNIEXPORT void JNICALL
Java_com_mideyy7_retrieve_speech_SpeechModel_nativeCancel(JNIEnv*, jobject, jlong handle) {
    reinterpret_cast<Transcriber*>(handle)->cancel();
}

extern "C" JNIEXPORT void JNICALL
Java_com_mideyy7_retrieve_speech_SpeechModel_nativeFree(JNIEnv*, jobject, jlong handle) {
    delete reinterpret_cast<Transcriber*>(handle);
}
