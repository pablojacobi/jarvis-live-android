// JNI wrapper around the TensorFlow Lite Micro audio frontend used by
// microWakeWord.
//
// Adapted from the microfeatures module of the Ava project
// (https://github.com/brownard/Ava) at commit
// 2c76f5106597b309ab97d4d586c24c5d872c85ae, Copyright the Ava authors,
// licensed under the Apache License, Version 2.0. Modified for Jarvis Live:
// reduced to the frontend configuration used by the wake-word model and
// wrapped for Android JNI.
//
// The vendored TensorFlow frontend is Apache-2.0 and kissfft is BSD-3-Clause.
// See third_party/NOTICE and third_party/LICENSE-APACHE-2.0 (also packed into
// the APK under assets/third_party/).
#include <jni.h>
#include <cstddef>
#include <cstdint>
#include <stdexcept>

#include "tensorflow/lite/experimental/microfrontend/lib/frontend.h"
#include "tensorflow/lite/experimental/microfrontend/lib/frontend_util.h"

namespace {
constexpr uint8_t kFeaturesStepSizeMs = 10;
constexpr uint8_t kFeatureSize = 40;
constexpr uint8_t kFeatureDurationMs = 30;
constexpr uint16_t kSampleRate = 16000;
constexpr uint16_t kSamplesPerChunk = kFeaturesStepSizeMs * (kSampleRate / 1000);
constexpr float kFloat32Scale = 0.0390625f;

class MicroFrontend {
public:
    MicroFrontend() {
        frontend_config_.window.size_ms = kFeatureDurationMs;
        frontend_config_.window.step_size_ms = kFeaturesStepSizeMs;
        frontend_config_.filterbank.num_channels = kFeatureSize;
        frontend_config_.filterbank.lower_band_limit = 125.0;
        frontend_config_.filterbank.upper_band_limit = 7500.0;
        frontend_config_.noise_reduction.smoothing_bits = 10;
        frontend_config_.noise_reduction.even_smoothing = 0.025;
        frontend_config_.noise_reduction.odd_smoothing = 0.06;
        frontend_config_.noise_reduction.min_signal_remaining = 0.05;
        frontend_config_.pcan_gain_control.enable_pcan = 1;
        frontend_config_.pcan_gain_control.strength = 0.95;
        frontend_config_.pcan_gain_control.offset = 80.0;
        frontend_config_.pcan_gain_control.gain_bits = 21;
        frontend_config_.log_scale.enable_log = 1;
        frontend_config_.log_scale.scale_shift = 6;

        if (!FrontendPopulateState(&frontend_config_, &frontend_state_, kSampleRate)) {
            FrontendFreeStateContents(&frontend_state_);
            throw std::runtime_error("FrontendPopulateState failed");
        }
        populated_ = true;
    }

    ~MicroFrontend() {
        if (populated_) {
            FrontendFreeStateContents(&frontend_state_);
        }
    }

    MicroFrontend(const MicroFrontend &) = delete;
    MicroFrontend &operator=(const MicroFrontend &) = delete;

    FrontendOutput processSamples(int16_t *samples, size_t *samples_read) {
        return FrontendProcessSamples(&frontend_state_, samples, kSamplesPerChunk, samples_read);
    }

    void reset() {
        FrontendReset(&frontend_state_);
    }

private:
    FrontendConfig frontend_config_{};
    FrontendState frontend_state_{};
    bool populated_ = false;
};

// Throws [message] as [class_name], but only if FindClass succeeds. Under
// extreme OOM FindClass returns nullptr with a pending exception and
// ThrowNew(nullptr, ...) would itself be a JNI error.
void ThrowJava(JNIEnv *env, const char *class_name, const char *message) {
    jclass clazz = env->FindClass(class_name);
    if (clazz == nullptr) {
        return;
    }
    env->ThrowNew(clazz, message);
    env->DeleteLocalRef(clazz);
}
}  // namespace

extern "C" {
static jclass process_output_class;
static jmethodID process_output_constructor;

JNIEXPORT void JNICALL
Java_com_pablojacobi_jarvislive_MicroFrontend_00024Companion_initJni(
        JNIEnv *env, jobject /*thiz*/, jclass process_output_cls) {
    process_output_class = reinterpret_cast<jclass>(env->NewGlobalRef(process_output_cls));
    if (process_output_class == nullptr) {
        return;
    }
    process_output_constructor = env->GetMethodID(process_output_class, "<init>", "([FI)V");
}

JNIEXPORT jlong JNICALL
Java_com_pablojacobi_jarvislive_MicroFrontend_newNativeFrontend(
        JNIEnv *env, jobject /*thiz*/) {
    try {
        return reinterpret_cast<jlong>(new MicroFrontend());
    } catch (const std::exception &error) {
        ThrowJava(env, "java/lang/IllegalStateException", error.what());
        return 0;
    }
}

JNIEXPORT void JNICALL
Java_com_pablojacobi_jarvislive_MicroFrontend_deleteNativeFrontend(
        JNIEnv *env, jobject /*thiz*/, jlong native_frontend) {
    // The closed sentinel is 0; arm64 heap pointers are tagged and can be negative.
    if (native_frontend == 0) {
        ThrowJava(env, "java/lang/IllegalStateException", "native frontend is closed");
        return;
    }
    delete reinterpret_cast<MicroFrontend *>(native_frontend);
}

JNIEXPORT void JNICALL
Java_com_pablojacobi_jarvislive_MicroFrontend_resetNativeFrontend(
        JNIEnv *env, jobject /*thiz*/, jlong native_frontend) {
    // The closed sentinel is 0; arm64 heap pointers are tagged and can be negative.
    if (native_frontend == 0) {
        ThrowJava(env, "java/lang/IllegalStateException", "native frontend is closed");
        return;
    }
    reinterpret_cast<MicroFrontend *>(native_frontend)->reset();
}

JNIEXPORT jobject JNICALL
Java_com_pablojacobi_jarvislive_MicroFrontend_processSamples(
        JNIEnv *env, jobject /*thiz*/, jlong native_frontend, jobject audio) {
    // The closed sentinel is 0; arm64 heap pointers are tagged and can be negative.
    if (native_frontend == 0) {
        ThrowJava(env, "java/lang/IllegalStateException", "native frontend is closed");
        return nullptr;
    }
    if (audio == nullptr) {
        ThrowJava(env, "java/lang/NullPointerException", "audio buffer is null");
        return nullptr;
    }
    auto *samples = reinterpret_cast<int16_t *>(env->GetDirectBufferAddress(audio));
    if (samples == nullptr) {
        ThrowJava(env, "java/lang/IllegalArgumentException", "audio must be a direct ByteBuffer");
        return nullptr;
    }
    const jlong capacity = env->GetDirectBufferCapacity(audio);
    if (capacity < static_cast<jlong>(kSamplesPerChunk * sizeof(int16_t))) {
        ThrowJava(env, "java/lang/IllegalArgumentException", "audio buffer is smaller than one 10 ms chunk");
        return nullptr;
    }

    auto *frontend = reinterpret_cast<MicroFrontend *>(native_frontend);
    size_t samples_read = 0;
    FrontendOutput output = frontend->processSamples(samples, &samples_read);

    jfloatArray features = env->NewFloatArray(static_cast<jsize>(output.size));
    if (features == nullptr) {
        return nullptr;
    }
    if (output.size > 0) {
        jfloat *values = env->GetFloatArrayElements(features, nullptr);
        if (values == nullptr) {
            return nullptr;
        }
        for (size_t i = 0; i < output.size; ++i) {
            values[i] = static_cast<float>(output.values[i]) * kFloat32Scale;
        }
        env->ReleaseFloatArrayElements(features, values, 0);
    }

    jobject result = env->NewObject(process_output_class, process_output_constructor, features,
                                    static_cast<jint>(samples_read));
    env->DeleteLocalRef(features);
    return result;
}
}  // extern "C"
