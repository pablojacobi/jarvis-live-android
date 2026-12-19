cmake_minimum_required(VERSION 3.22.1)

project("jarvisfeatures")

add_library(${CMAKE_PROJECT_NAME} SHARED
        tensorflow/lite/experimental/microfrontend/lib/kiss_fft_int16.cc
        tensorflow/lite/experimental/microfrontend/lib/fft.cc
        tensorflow/lite/experimental/microfrontend/lib/fft_util.cc
        tensorflow/lite/experimental/microfrontend/lib/filterbank.c
        tensorflow/lite/experimental/microfrontend/lib/filterbank_util.c
        tensorflow/lite/experimental/microfrontend/lib/frontend.c
        tensorflow/lite/experimental/microfrontend/lib/frontend_util.c
        tensorflow/lite/experimental/microfrontend/lib/log_lut.c
        tensorflow/lite/experimental/microfrontend/lib/log_scale.c
        tensorflow/lite/experimental/microfrontend/lib/log_scale_util.c
        tensorflow/lite/experimental/microfrontend/lib/noise_reduction.c
        tensorflow/lite/experimental/microfrontend/lib/noise_reduction_util.c
        tensorflow/lite/experimental/microfrontend/lib/pcan_gain_control.c
        tensorflow/lite/experimental/microfrontend/lib/pcan_gain_control_util.c
        tensorflow/lite/experimental/microfrontend/lib/window.c
        tensorflow/lite/experimental/microfrontend/lib/window_util.c
        MicroFrontend.cpp
)
set(BASEPATH "${CMAKE_SOURCE_DIR}")
include_directories("${BASEPATH}" "${BASEPATH}/kissfft")
